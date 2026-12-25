plugins {
    id("com.android.application")
    jacoco
}

val appVersionName = "0.2.5"
val appVersionCode = 8

base {
    archivesName.set("kapan-v$appVersionName")
}

android {
    namespace = "com.vanipy.kapan"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vanipy.kapan"
        minSdk = 26
        targetSdk = 34
        versionCode = appVersionCode
        versionName = appVersionName
        // The device test that proves the countdown notification through a real SystemUI.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val ks = System.getenv("KAPAN_KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("KAPAN_STORE_PASSWORD")
                keyAlias = System.getenv("KAPAN_KEY_ALIAS")
                keyPassword = System.getenv("KAPAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // The unit-test run has to record coverage at all, or the report is skipped and the
            // gate verifies nothing.
            enableUnitTestCoverage = true
        }
        release {
            if (System.getenv("KAPAN_KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Robolectric defines the app's classes in its own sandbox classloader, which reports no
            // source location; without this every class a Robolectric test exercises is measured as
            // if it never ran. jdk.internal.* is out because the JDK's loader is not this app's code.
            all {
                it.extensions.configure<org.gradle.testing.jacoco.plugins.JacocoTaskExtension> {
                    setIncludeNoLocationClasses(true)
                    setExcludes(listOf("jdk.internal.*"))
                }
                // Robolectric resolves the Android framework jar it runs against itself, at test
                // time, from repo1.maven.org, and a hiccup there reads as every test failing before
                // an assertion runs (kapan, 24 December 2026: 91 of 113 tests failed with an
                // IOException inside MavenArtifactFetcher). It fetches from Google's Maven Central
                // mirror instead, the way unggah, sanggup and menit do, so a flaky origin does not
                // turn into red tests. With -ProbolectricBundleDir=<dir> it reads the framework jar
                // from that directory and fetches nothing; tools/bundle_robolectric.py builds the
                // directory from what a networked test run already resolved, so no version is
                // written down by hand.
                it.systemProperty("robolectric.dependency.repo.id", "central-mirror")
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2",
                )
                val bundle = project.findProperty("robolectricBundleDir") as String?
                if (bundle != null) {
                    it.systemProperty(
                        "robolectric.dependency.dir",
                        rootProject.file(bundle).absolutePath,
                    )
                }
            }
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}

// ---- coverage ------------------------------------------------------------------------------
// The measured classes are the ones the build actually writes, read from the directory rather than
// a guessed path. R and BuildConfig are generated from the manifest and resources, not written in
// this repo, so they are the only classes left out.
jacoco { toolVersion = "0.8.16" }

val appClasses = fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) {
    include("com/vanipy/kapan/**")
    exclude("**/R.class", "**/R\$*.class", "**/BuildConfig.class")
}

// Both layouts AGP has used for the unit-test execution data, listed together: an empty
// executionData set makes the report task skip silently, which reads as "nothing to report".
val unitData = fileTree(layout.buildDirectory) {
    include("outputs/unit_test_code_coverage/debugUnitTest/**/*.exec")
    include("jacoco/testDebugUnitTest.exec")
}

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testDebugUnitTest")
    classDirectories.setFrom(appClasses)
    sourceDirectories.setFrom(files("src/main/java"))
    executionData.setFrom(unitData)
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(true)
    }
}
