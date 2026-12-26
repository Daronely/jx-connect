plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.jxconnect.inbox"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.jxconnect.inbox"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "0.20"
    }
    sourceSets["main"].assets.srcDir("../app/src/main/assets")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging.resources.excludes += setOf("META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA")
}
kotlin.sourceSets.getByName("main").kotlin.apply {
    srcDir("../app/src/main/java")
    include("**/InboxHost.kt", "**/InboxIdentity.kt", "**/InboxPairing.kt")
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation("org.jmdns:jmdns:3.6.1")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.80")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.5.3")
}
