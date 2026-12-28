plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val gdxVersion = "1.14.2"
val abiNames = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
val nativeJars = abiNames.associateWith { abi ->
    configurations.detachedConfiguration(
        dependencies.create("com.badlogicgames.gdx:gdx-platform:$gdxVersion:natives-$abi")
    ).apply { isTransitive = false }
}
val unpackGdx by tasks.registering(Sync::class) {
    for ((abi, jars) in nativeJars) {
        from({ zipTree(jars.singleFile) }) {
            include("*.so")
            into(abi)
        }
    }
    into(layout.buildDirectory.dir("natives"))
}
android {
    namespace = "dev.apex.racing"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.apex.racing"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.4.0"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets["main"].apply {
        assets.srcDir(rootProject.file("assets"))
        jniLibs.srcDir(layout.buildDirectory.dir("natives"))
    }
}
kotlin { sourceSets["main"].kotlin.srcDir("src/shared/kotlin") }
tasks.named("preBuild") { dependsOn(unpackGdx) }
dependencies {
    implementation(project(":simulation"))
    implementation(project(":rendering"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.badlogicgames.gdx:gdx:$gdxVersion")
    implementation("com.badlogicgames.gdx:gdx-backend-android:$gdxVersion")
}
