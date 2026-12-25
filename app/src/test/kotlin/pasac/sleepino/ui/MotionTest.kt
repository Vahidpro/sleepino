package pasac.sleepino.ui

import androidx.compose.animation.core.SnapSpec
import androidx.compose.ui.unit.Dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
 @Test fun tokenDurationsStayWithinInteractiveBudget() {
  assertTrue(MotionTokens.PressDownMs < MotionTokens.PressReleaseMs)
  assertTrue(MotionTokens.ExitMs <= MotionTokens.StandardMs)
  assertTrue(MotionTokens.StandardMs <= MotionTokens.HeroSwapMs)
  // PresentationTest advances 640ms expecting outgoing hero state to be gone.
  assertTrue(MotionTokens.HeroSwapMs < 640)
  assertTrue(MotionTokens.StandardMs < MotionTokens.ThemeMs)
  assertTrue(MotionTokens.ThemeMs < MotionTokens.SkyMs)
 }

 @Test fun reducedMotionSpecsSnapImmediately() {
  assertTrue(motionSpec<Float>(reduced = true) is SnapSpec)
  assertTrue(enterSpec<Float>(reduced = true) is SnapSpec)
  assertTrue(exitSpec<Float>(reduced = true) is SnapSpec)
  assertTrue(softSpring<Dp>(reduced = true) is SnapSpec)
 }

 @Test fun directionalSlideRespectsLayoutDirection() {
  assertEquals(1, slideDirectionSign(forward = true, isRtl = false))
  assertEquals(-1, slideDirectionSign(forward = false, isRtl = false))
  assertEquals(-1, slideDirectionSign(forward = true, isRtl = true))
  assertEquals(1, slideDirectionSign(forward = false, isRtl = true))
 }

 @Test fun staggerDelayIsBoundedAndMonotonic() {
  assertEquals(0L, staggerDelayMillis(-1))
  assertEquals(0L, staggerDelayMillis(0))
  assertTrue(staggerDelayMillis(1) < staggerDelayMillis(2))
  assertEquals(staggerDelayMillis(5), staggerDelayMillis(12))
  assertTrue(staggerDelayMillis(10) <= 250L)
 }
}
