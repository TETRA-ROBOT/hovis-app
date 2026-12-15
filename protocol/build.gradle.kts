// Pure-Kotlin HOVIS DRC protocol: packet builder, command builders, control tables. No Android code.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
