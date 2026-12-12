plugins { id("com.android.application") }
val kleidi = providers.gradleProperty("msaKleidiAI").orElse("OFF")
require(kleidi.get() in listOf("ON", "OFF"))
val policySource = rootProject.file("../../skills/software-development/msa-rea/SKILL.md")
val policyAssets = layout.buildDirectory.dir("generated/msa-policy")
val stagePolicy by tasks.registering(Copy::class) {
    doFirst { require(policySource.isFile) { "Build from the msa-agent repository; REA policy missing" } }
    from(policySource)
    rename { "MSA_REA_POLICY.md" }
    into(policyAssets)
}
android {
    namespace = "com.ifxhelper.msa"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = "29.0.13113456"
    defaultConfig {
        applicationId = "com.ifxhelper.msa"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-staging"
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { arguments += listOf("-DMSA_KLEIDIAI=${kleidi.get()}", "-DANDROID_STL=c++_shared") } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.6" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets.getByName("main").assets.srcDir(policyAssets)
}
tasks.named("preBuild") { dependsOn(stagePolicy) }
