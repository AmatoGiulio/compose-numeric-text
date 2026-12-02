plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    `maven-publish`
    signing
}
android {
    namespace = "com.numerictext.compose"
    compileSdk = 35
    defaultConfig { minSdk = 26; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    sourceSets["main"].java.srcDir("src/main/kotlin")
    sourceSets["test"].java.srcDir("src/test/kotlin")
    publishing { singleVariant("release") { withSourcesJar() } }
}
dependencies {
    api(platform("androidx.compose:compose-bom:2024.12.01"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-text")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    // Older transitive Espresso uses InputManager reflection removed on recent Android.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.withType<org.gradle.jvm.tasks.Jar>().matching { it.name == "sourceReleaseJar" }.configureEach {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    metaInf { from(rootProject.file("LICENSE")) { into("compose-numeric-text") } }
}

val apiDocs = tasks.register<Jar>("releaseApiDocsJar") {
    archiveClassifier.set("javadoc")
    from(rootProject.file("README.md"))
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "io.github.amatogiulio"
            artifactId = "compose-numeric-text"
            version = "0.1.0"
            artifact(apiDocs)
            afterEvaluate { from(components["release"]) }
            pom {
                name.set("Compose Numeric Text")
                description.set("Animated numeric text for Android Jetpack Compose")
                url.set("https://github.com/AmatoGiulio/compose-numeric-text")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/license/mit")
                    }
                }
                developers {
                    developer {
                        id.set("AmatoGiulio")
                        name.set("Giulio Amato")
                    }
                }
                scm {
                    connection.set("scm:git:https://github.com/AmatoGiulio/compose-numeric-text.git")
                    url.set("https://github.com/AmatoGiulio/compose-numeric-text")
                }
            }
        }
    }
    repositories {
        maven {
            name = "releaseStaging"
            url = uri(layout.buildDirectory.dir("maven"))
        }
    }
}

if (providers.gradleProperty("signRelease").isPresent) {
    signing {
        useGpgCmd()
        sign(publishing.publications.named("release").get())
    }
}
