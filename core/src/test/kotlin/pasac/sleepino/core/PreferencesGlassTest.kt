package pasac.sleepino.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferencesGlassTest {
 private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

 @Test fun liquidGlassDefaultsToFalse() {
  assertFalse(Preferences().liquidGlass)
 }

 @Test fun legacyJsonWithoutLiquidGlassDecodesAsFalse() {
  val decoded = json.decodeFromString<Preferences>("""{"theme":"DARK","unknownKey":123}""")
  assertFalse(decoded.liquidGlass)
  assertEquals(ThemeMode.DARK, decoded.theme)
 }

 @Test fun roundTripPreservesLiquidGlassEnabled() {
  val original = Preferences(liquidGlass = true, theme = ThemeMode.LIGHT)
  val encoded = json.encodeToString(original)
  val decoded = json.decodeFromString<Preferences>(encoded)
  assertTrue(decoded.liquidGlass)
  assertEquals(ThemeMode.LIGHT, decoded.theme)
 }
}
