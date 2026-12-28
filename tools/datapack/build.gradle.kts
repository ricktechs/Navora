plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

application {
    mainClass = "com.navora.tools.datapack.MainKt"
    applicationDefaultJvmArgs = listOf("-Xmx3g")
}

// The app's own schema, exported by Room, so the database written here is the one the app expects.
sourceSets.main {
    resources.srcDir(rootProject.file("core/data/schemas/com.navora.core.data.RoadDatabase"))
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.gson)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.osmpbf)
    implementation(libs.sqlite.jdbc)
    testImplementation(libs.junit)
}
