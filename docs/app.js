(() => {
  const PRESETS = {
    runwalk: { label: "5:00 / 10:00 × 3", set1: 300, set2: 600, sets: 3, startElapsedMs: 110_000 },
    tabata: { label: "0:20 / 0:10 × 8", set1: 20, set2: 10, sets: 8, startElapsedMs: 0 },
    hiit: { label: "0:40 / 0:20 × 6", set1: 40, set2: 20, sets: 6, startElapsedMs: 0 },
    single: { label: "1:00 / 0:00 × 5", set1: 60, set2: 0, sets: 5, startElapsedMs: 0 },
  };

  const COLORS = {
    outer: "#4FC3F7",
    outerTrack: "rgba(79, 195, 247, 0.20)",
    set1: "#FF7043",
    set1Track: "rgba(255, 112, 67, 0.22)",
    set2: "#26E6A4",
    set2Track: "rgba(38, 230, 164, 0.22)",
    ambientActive: "#8A8A8A",
    ambientSecondary: "#5E5E5E",
    ambientTrack: "#262626",
  };

  const canvas = document.getElementById("demo-canvas");
  const ctx = canvas.getContext("2d");
  const watchScreen = document.getElementById("watch-screen");
  const timeEl = document.getElementById("watch-time");
  const phaseEl = document.getElementById("watch-phase");
  const statusEl = document.getElementById("demo-status");
  const playPauseBtn = document.getElementById("btn-play-pause");
  const resetBtn = document.getElementById("btn-reset");
  const speedBtn = document.getElementById("btn-speed");
  const ambientBtn = document.getElementById("btn-ambient");
  const soundBtn = document.getElementById("btn-sound");
  const presetBtns = Array.from(document.querySelectorAll("[data-preset]"));

  const ICONS = {
    pause: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>',
    play: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.14v13.72a1 1 0 0 0 1.53.85l10.5-6.86a1 1 0 0 0 0-1.7L9.53 4.29A1 1 0 0 0 8 5.14z"/></svg>',
    replay: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 5V2L7 6.5 12 11V8a5 5 0 1 1-4.58 7H5.26A7 7 0 1 0 12 5z"/></svg>',
  };

  let config = PRESETS.tabata;
  let elapsedMs = 0;
  let isRunning = true;
  let isAmbient = false;
  let speedMultiplier = 1;
  let soundEnabled = false;
  let lastFrameTime = performance.now();
  let lastTransitionCount = 0;
  let audioCtx = null;

  // Web Audio synthesis matching WorkoutAlertPlayer.kt (880Hz ping, 880->1318.51Hz complete chime)
  function ensureAudio() {
    if (!audioCtx) {
      const AudioContextCtor = window.AudioContext || window.webkitAudioContext;
      if (AudioContextCtor) {
        audioCtx = new AudioContextCtor();
      }
    }
    if (audioCtx && audioCtx.state === "suspended") {
      audioCtx.resume();
    }
  }

  function playTone(freq, startOffsetSec, durationSec) {
    if (!audioCtx) return;
    const now = audioCtx.currentTime + startOffsetSec;
    const osc1 = audioCtx.createOscillator();
    const osc2 = audioCtx.createOscillator();
    const gain = audioCtx.createGain();
    const harmGain = audioCtx.createGain();

    osc1.type = "sine";
    osc1.frequency.setValueAtTime(freq, now);
    osc2.type = "sine";
    osc2.frequency.setValueAtTime(freq * 2, now);

    harmGain.gain.setValueAtTime(0.28, now);
    gain.gain.setValueAtTime(0.0001, now);
    gain.gain.linearRampToValueAtTime(0.22, now + 0.008);
    gain.gain.exponentialRampToValueAtTime(0.0001, now + durationSec);

    osc1.connect(gain);
    osc2.connect(harmGain);
    harmGain.connect(gain);
    gain.connect(audioCtx.destination);

    osc1.start(now);
    osc2.start(now);
    osc1.stop(now + durationSec + 0.02);
    osc2.stop(now + durationSec + 0.02);
  }

  function playIntervalPing() {
    if (!soundEnabled) return;
    ensureAudio();
    playTone(880, 0, 0.28);
  }

  function playCompleteChime() {
    if (!soundEnabled) return;
    ensureAudio();
    playTone(880, 0, 0.28);
    playTone(1318.51, 0.22, 0.45);
  }

  function evaluate(cfg, rawElapsedMs) {
    const set1Ms = cfg.set1 * 1000;
    const set2Ms = cfg.set2 * 1000;
    const cycleMs = set1Ms + set2Ms;
    const totalMs = cycleMs * cfg.sets;
    const hasSet2 = cfg.set2 > 0;
    const transitionsPerCycle = hasSet2 ? 2 : 1;
    const set1Fraction = cycleMs > 0 ? set1Ms / cycleMs : 1;
    const clamped = Math.max(0, Math.min(rawElapsedMs, totalMs));

    if (clamped >= totalMs) {
      return {
        currentSetIndex: cfg.sets - 1,
        phase: hasSet2 ? "SET_2" : "SET_1",
        remainingMs: 0,
        outerProgress: 1,
        innerProgress: 1,
        set1Fraction,
        transitionCount: cfg.sets * transitionsPerCycle,
        isCompleted: true,
      };
    }

    const cycleIndex = Math.floor(clamped / cycleMs);
    const elapsedInCycle = clamped % cycleMs;
    if (elapsedInCycle < set1Ms) {
      return {
        currentSetIndex: cycleIndex,
        phase: "SET_1",
        remainingMs: set1Ms - elapsedInCycle,
        outerProgress: clamped / totalMs,
        innerProgress: elapsedInCycle / cycleMs,
        set1Fraction,
        transitionCount: cycleIndex * transitionsPerCycle,
        isCompleted: false,
      };
    }

    return {
      currentSetIndex: cycleIndex,
      phase: "SET_2",
      remainingMs: cycleMs - elapsedInCycle,
      outerProgress: clamped / totalMs,
      innerProgress: elapsedInCycle / cycleMs,
      set1Fraction,
      transitionCount: cycleIndex * transitionsPerCycle + 1,
      isCompleted: false,
    };
  }

  function formatMmSs(remainingMs) {
    const totalSeconds = Math.ceil(Math.max(0, remainingMs) / 1000);
    const m = Math.floor(totalSeconds / 60);
    const s = totalSeconds % 60;
    return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  }

  function drawDivider(cx, cy, radius, strokeWidth, angleRad, dividerWidth) {
    const cosA = Math.cos(angleRad);
    const sinA = Math.sin(angleRad);
    const rInner = radius - strokeWidth / 2 - 1;
    const rOuter = radius + strokeWidth / 2 + 1;
    ctx.beginPath();
    ctx.strokeStyle = "#000000";
    ctx.lineWidth = dividerWidth;
    ctx.lineCap = "butt";
    ctx.moveTo(cx + rInner * cosA, cy + rInner * sinA);
    ctx.lineTo(cx + rOuter * cosA, cy + rOuter * sinA);
    ctx.stroke();
  }

  function renderRings(state) {
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const rect = canvas.getBoundingClientRect();
    const size = Math.round(rect.width);
    if (canvas.width !== size * dpr || canvas.height !== size * dpr) {
      canvas.width = size * dpr;
      canvas.height = size * dpr;
    }

    ctx.save();
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, size, size);

    const cx = size / 2;
    const cy = size / 2;
    const outerStroke = isAmbient ? 3.2 : 9.5;
    const innerStroke = isAmbient ? 4.0 : 14.5;
    const edgeMargin = 8;
    const ringGap = 8;

    const outerRadius = size / 2 - edgeMargin - outerStroke / 2;
    const innerRadius = outerRadius - outerStroke / 2 - ringGap - innerStroke / 2;
    const startTop = -Math.PI / 2;
    const fullCircle = Math.PI * 2;

    const outerColor = isAmbient ? COLORS.ambientActive : COLORS.outer;
    const outerTrack = isAmbient ? COLORS.ambientTrack : COLORS.outerTrack;
    const set1Color = isAmbient ? COLORS.ambientActive : COLORS.set1;
    const set1Track = isAmbient ? COLORS.ambientTrack : COLORS.set1Track;
    const set2Color = isAmbient ? COLORS.ambientSecondary : COLORS.set2;
    const set2Track = isAmbient ? COLORS.ambientTrack : COLORS.set2Track;

    // Outer track
    ctx.beginPath();
    ctx.strokeStyle = outerTrack;
    ctx.lineWidth = outerStroke;
    ctx.lineCap = "butt";
    ctx.arc(cx, cy, outerRadius, startTop, startTop + fullCircle);
    ctx.stroke();

    // Outer remaining (drains clockwise from 12 o'clock)
    const outerElapsed = fullCircle * state.outerProgress;
    const outerRemaining = Math.max(0, fullCircle - outerElapsed);
    if (outerRemaining > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = outerColor;
      ctx.lineWidth = outerStroke;
      ctx.arc(cx, cy, outerRadius, startTop + outerElapsed, startTop + fullCircle);
      ctx.stroke();
    }

    // Inner tracks
    const set1Sweep = fullCircle * state.set1Fraction;
    const set2Sweep = Math.max(0, fullCircle - set1Sweep);

    if (set1Sweep > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = set1Track;
      ctx.lineWidth = innerStroke;
      ctx.arc(cx, cy, innerRadius, startTop, startTop + set1Sweep);
      ctx.stroke();
    }

    if (set2Sweep > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = set2Track;
      ctx.lineWidth = innerStroke;
      ctx.arc(cx, cy, innerRadius, startTop + set1Sweep, startTop + fullCircle);
      ctx.stroke();
    }

    // Inner remaining arcs
    const cycleElapsed = fullCircle * state.innerProgress;
    const set1Elapsed = Math.min(cycleElapsed, set1Sweep);
    const set1Remaining = Math.max(0, set1Sweep - set1Elapsed);
    const set2Elapsed = Math.max(0, cycleElapsed - set1Sweep);
    const set2Remaining = Math.max(0, set2Sweep - set2Elapsed);

    if (set1Remaining > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = set1Color;
      ctx.lineWidth = innerStroke;
      ctx.arc(cx, cy, innerRadius, startTop + set1Elapsed, startTop + set1Sweep);
      ctx.stroke();
    }

    if (set2Remaining > 0.001) {
      ctx.beginPath();
      ctx.strokeStyle = set2Color;
      ctx.lineWidth = innerStroke;
      ctx.arc(cx, cy, innerRadius, startTop + set1Sweep + set2Elapsed, startTop + fullCircle);
      ctx.stroke();
    }

    // Crisp separator notches
    if (state.set1Fraction > 0 && state.set1Fraction < 1) {
      const dividerW = isAmbient ? 2 : 3.2;
      drawDivider(cx, cy, innerRadius, innerStroke, startTop, dividerW);
      drawDivider(cx, cy, innerRadius, innerStroke, startTop + set1Sweep, dividerW);
    }

    ctx.restore();
  }

  function updateUI(state) {
    timeEl.textContent = formatMmSs(state.remainingMs);
    if (state.isCompleted) {
      phaseEl.textContent = "DONE";
      phaseEl.style.color = COLORS.outer;
      statusEl.textContent = `Completed • ${config.sets}/${config.sets}`;
      playPauseBtn.innerHTML = ICONS.replay;
      playPauseBtn.setAttribute("aria-label", "Restart demo timer");
    } else {
      const isSet1 = state.phase === "SET_1";
      phaseEl.textContent = isSet1 ? "SET 1" : "SET 2";
      phaseEl.style.color = isSet1 ? COLORS.set1 : COLORS.set2;
      statusEl.textContent = `${isSet1 ? "Set 1" : "Set 2"} • ${state.currentSetIndex + 1}/${config.sets}`;
      playPauseBtn.innerHTML = isRunning ? ICONS.pause : ICONS.play;
      playPauseBtn.setAttribute("aria-label", isRunning ? "Pause demo timer" : "Resume demo timer");
    }

    watchScreen.classList.toggle("is-ambient", isAmbient);
    renderRings(state);
  }

  function selectPreset(key) {
    config = PRESETS[key];
    elapsedMs = config.startElapsedMs;
    isRunning = true;
    const state = evaluate(config, elapsedMs);
    lastTransitionCount = state.transitionCount;
    presetBtns.forEach((btn) => {
      btn.classList.toggle("is-active", btn.dataset.preset === key);
    });
    updateUI(state);
  }

  function tick(now) {
    const dt = Math.min(now - lastFrameTime, 100);
    lastFrameTime = now;

    const totalMs = (config.set1 + config.set2) * 1000 * config.sets;
    if (isRunning && elapsedMs < totalMs) {
      elapsedMs = Math.min(totalMs, elapsedMs + dt * speedMultiplier);
      const state = evaluate(config, elapsedMs);
      if (state.transitionCount > lastTransitionCount) {
        lastTransitionCount = state.transitionCount;
        if (state.isCompleted) {
          isRunning = false;
          playCompleteChime();
        } else {
          playIntervalPing();
        }
      }
      updateUI(state);
    }

    requestAnimationFrame(tick);
  }

  playPauseBtn.addEventListener("click", () => {
    const totalMs = (config.set1 + config.set2) * 1000 * config.sets;
    if (elapsedMs >= totalMs) {
      elapsedMs = 0;
      lastTransitionCount = 0;
      isRunning = true;
    } else {
      isRunning = !isRunning;
    }
    updateUI(evaluate(config, elapsedMs));
  });

  resetBtn.addEventListener("click", () => {
    elapsedMs = 0;
    lastTransitionCount = 0;
    isRunning = true;
    updateUI(evaluate(config, elapsedMs));
  });

  speedBtn.addEventListener("click", () => {
    speedMultiplier = speedMultiplier === 1 ? 10 : 1;
    speedBtn.classList.toggle("is-active", speedMultiplier > 1);
    speedBtn.textContent = speedMultiplier > 1 ? "Speed: 10×" : "Speed: 1×";
  });

  ambientBtn.addEventListener("click", () => {
    isAmbient = !isAmbient;
    ambientBtn.classList.toggle("is-active", isAmbient);
    updateUI(evaluate(config, elapsedMs));
  });

  soundBtn.addEventListener("click", () => {
    soundEnabled = !soundEnabled;
    soundBtn.classList.toggle("is-active", soundEnabled);
    soundBtn.textContent = soundEnabled ? "Chimes: On" : "Chimes: Off";
    if (soundEnabled) {
      playIntervalPing();
    }
  });

  presetBtns.forEach((btn) => {
    btn.addEventListener("click", () => selectPreset(btn.dataset.preset));
  });

  // Copy buttons for CLI commands
  document.querySelectorAll("[data-copy]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const targetId = btn.getAttribute("data-copy");
      const codeEl = document.getElementById(targetId);
      if (!codeEl) return;
      try {
        await navigator.clipboard.writeText(codeEl.textContent.trim());
        const prev = btn.textContent;
        btn.textContent = "Copied";
        btn.classList.add("copied");
        setTimeout(() => {
          btn.textContent = prev;
          btn.classList.remove("copied");
        }, 1600);
      } catch {
        // Fallback ignored if clipboard API unavailable
      }
    });
  });

  window.addEventListener("resize", () => updateUI(evaluate(config, elapsedMs)));

  selectPreset("tabata");
  requestAnimationFrame(tick);
})();
