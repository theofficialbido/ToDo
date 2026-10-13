plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(17) }

dependencies {
    // Android supplies org.json itself; the desktop app and the tests bring the library.
    compileOnly(libs.json.test)
    testImplementation(libs.json.test)
    testImplementation(libs.junit)
}
