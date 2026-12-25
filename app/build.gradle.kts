plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.universal.agent"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.universal.agent"
        minSdk = 30
        targetSdk = 36
        versionCode = 291
        versionName = "0.2.20"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        compose = true
        aidl = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
// Ship the same reviewed casebook used by the teaching documentation, without copying it by hand.
val rewardTeachingResources by tasks.registering(Copy::class) {
    from(rootProject.file("docs/reward-demonstrations-v1.json"))
    into(layout.buildDirectory.dir("generated/rewardTeachingResources"))
}
android.sourceSets.getByName("main").resources.srcDir(layout.buildDirectory.dir("generated/rewardTeachingResources").get().asFile)
tasks.named("preBuild").configure { dependsOn(rewardTeachingResources) }
dependencies {
    implementation("com.google.zxing:core:3.5.4")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}

// The debug unit-test classpath provides the JVM org.json implementation instead of Android stubs.
tasks.register<JavaExec>("replayOrbit") {
    group = "verification"
    description = "Replay private Orbit JSONL recordings offline with -PreplayDir=<directory>"
    dependsOn("compileDebugUnitTestKotlin")
    classpath = files(provider { tasks.named<Test>("testDebugUnitTest").get().classpath })
    mainClass.set("com.universal.agent.ReplayCli")
    val folder = providers.gradleProperty("replayDir")
    val spec = providers.gradleProperty("pipelineFile").orElse("src/main/assets/pipelines/mlbb-daily.json")
    doFirst {
        require(folder.isPresent) { "Pass -PreplayDir=<absolute directory>" }
        args(spec.get(), folder.get())
    }
}
