// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

// Automatically restore debug.keystore from debug.keystore.base64 when building from an exported ZIP
// so Android Studio and `./gradlew assembleDebug` build APKs out-of-the-box without manual setup.
run {
  val keystoreFile = rootProject.file("debug.keystore")
  val base64File = rootProject.file("debug.keystore.base64")
  if (!keystoreFile.exists() && base64File.exists()) {
    val cleanBase64 = base64File.readText().replace(Regex("\\s+"), "")
    if (cleanBase64.isNotEmpty()) {
      keystoreFile.writeBytes(java.util.Base64.getDecoder().decode(cleanBase64))
    }
  }
}
