plugins {
    // Same versions RootEncoder 2.8.2 is built with (it needs a new Kotlin to read its classes).
    id("com.android.application") version "9.3.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
    id("com.chaquo.python") version "17.2.0" apply false      // runs the bot's Python brain
}
