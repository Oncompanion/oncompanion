<!-- Co-authored-by: Claude Code <noreply@anthropic.com> -->
# Scan steps

The scan's steps, "Photo · Check · Review", under the top bar of each scan screen: the steps done
ticked, the current one filled, the ones to come outlined. Rendered from `ScanStepsTest` using
Robolectric, with a drawn page standing in for the photo and an empty viewfinder: run
`./gradlew testDebugUnitTest --tests '*ScanStepsTest'`, then copy `scan-steps-camera.png`,
`-check.png`, `-reading.png`, `-couldnt-read.png` and `-landscape.png` from
`app/build/outputs/screenshots`.

| Camera | Check the photo | Reading | Couldn't read |
|---|---|---|---|
| ![Camera](camera.png) | ![Check the photo](check.png) | ![Reading](reading.png) | ![Couldn't read](couldnt-read.png) |

![Check the photo in landscape at 200% font](landscape.png)
