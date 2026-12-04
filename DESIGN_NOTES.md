# Design study, patterns adopted (Dec 4)

References read:
1. M3 transition patterns: https://m3.material.io/styles/motion/transitions/transition-patterns
2. M3 easing and duration tokens: https://m3.material.io/styles/motion/easing-and-duration/tokens-specs
3. M3 bottom sheets: https://m3.material.io/components/bottom-sheets/guidelines
4. Android haptics guidance: https://m2.material.io/design/platform-guidance/android-haptics.html
5. Google Lens redesign (opens on camera, mode names at bottom, swipe to switch): https://9to5google.com/2020/09/11/google-lens-camera-redesign/ and https://9to5google.com/2025/01/14/google-lens-camera-launch/
6. Google Camera Pixel 8 redesign (controls at the bottom for reach): https://9to5google.com/2023/08/19/google-camera-redesign-pixel-8/
7. Scanner UX breakdown (reticle locks onto the code, verdict pulse, result sheet rises, short success buzz): https://www.designlounge.live/p/phone-qr-scanner

Patterns to apply:
1. Scan and Create are top-level peers: M3 top-level fade-through (out fades fast, in fades with a 0.94 to 1 settle), emphasized-decelerate cubic-bezier(0.05,0.7,0.1,1), about 340 ms. No slide.
2. Mode pill is draggable like Lens/Camera: the pill follows the finger, releasing past 40% switches with a spring. Tap still works. CLOCK_TICK haptic.
3. Result card acts as a bottom sheet: enters from the bottom edge on a spring, drag down to dismiss.
4. Verdict edge pulse: a brief green inset glow on read, with a short success haptic. Errors shake and use a heavier haptic.
5. Haptics: tick on mode change, confirm on read, reject on error. Few patterns, system constants only.
6. Sheets for secure input stay ModalBottomSheet (M3), max 50% initial height rule noted.
