import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutlibraries)
    alias(libs.plugins.kover)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val baseApplicationId = "com.wafflehq.lightdeck"
val devPackage = providers.gradleProperty("devPackage").map { it.toBoolean() }.getOrElse(false)

extensions.configure<ApplicationExtension> {
    namespace = "com.wafflehq.lightdeck"
    compileSdk = libs.versions.compile.sdk.get().toInt()

    defaultConfig {
        applicationId = if (devPackage) "dev.$baseApplicationId" else baseApplicationId
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("long", "BUILD_TIME_MILLIS", "${System.currentTimeMillis()}L")
    }

    androidResources {
        localeFilters += listOf("en", "de")
    }

    signingConfigs {
        create("release") {
            storeFile = localProperties.getProperty("RELEASE_STORE_FILE")?.let { file(it) }
            storePassword = localProperties.getProperty("RELEASE_STORE_PASSWORD")
            keyAlias = localProperties.getProperty("RELEASE_KEY_ALIAS")
            keyPassword = localProperties.getProperty("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release").takeIf {
                localProperties.getProperty("RELEASE_STORE_FILE") != null
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("debug").assets.directories.add("$projectDir/schemas")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/DEPENDENCIES"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

afterEvaluate {
    tasks.withType<com.mikepenz.aboutlibraries.plugin.BaseAboutLibrariesTask>().configureEach {
        pomFiles.setFrom()
    }
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "com.wafflehq.lightdeck.HomeDeckApp",
                    "com.wafflehq.lightdeck.MainActivity",
                    "com.wafflehq.lightdeck.MainActivity\$*",
                    "com.wafflehq.lightdeck.di.*",
                    "com.wafflehq.lightdeck.ui.widget.*",
                    "com.wafflehq.lightdeck.data.history.HistorySyncWorker*",
                    "com.wafflehq.lightdeck.data.widget.WidgetRefreshWorker*",
                    "com.wafflehq.lightdeck.data.widget.WorkManagerWidgetRefreshScheduler*",
                    "com.wafflehq.lightdeck.data.widget.HeatingWidgetWorker*",
                    "com.wafflehq.lightdeck.data.widget.WorkManagerHeatingWorkScheduler*",
                    "com.wafflehq.lightdeck.data.security.AndroidKeystoreKeyProvider",
                    "com.wafflehq.lightdeck.data.trv.Android*",
                    "com.wafflehq.lightdeck.ui.theme.*",
                    "com.wafflehq.lightdeck.domain.colortheme.*",
                    "*ComposableSingletons*",
                    "*.BuildConfig",
                    "*_HiltModules*",
                    "*_Factory",
                    "*_Factory\$*",
                    "*_MembersInjector",
                    "*_Impl",
                    "*_Impl\$*",
                    "Hilt_*",
                    "*Hilt_*",
                    "dagger.hilt.*",
                    "hilt_aggregated_deps.*"
                )
            }
        }
        total {
            verify {
                rule("Line coverage") {
                    minBound(80)
                }
            }
            html { onCheck = false }
            xml { onCheck = false }
        }
    }
}

dependencies {
    implementation(project(":lib:ui-core"))
    implementation(project(":lib:navigation"))
    implementation(project(":lib:settings"))
    implementation(project(":lib:gemini"))
    implementation(project(":lib:quickpicker"))
    implementation(project(":shared"))
    implementation(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.lifecycle.viewmodel.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.androidx.core)
    implementation(libs.okhttp)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    implementation(libs.work.runtime.ktx)

    constraints {
        implementation("com.google.guava:guava:${libs.versions.guava.get()}") {
            because("google-api-client transitively pulls the JRE flavor of Guava, the Android flavor is the one meant for this app")
        }
        implementation("org.jetbrains.compose.material3:material3:${libs.versions.compose.multiplatform.material3.get()}") {
            because("aboutlibraries-compose-m3 transitively pulls a beta artifact, pre-release artifacts are not allowed")
        }
        implementation("org.jetbrains.compose.material:material-ripple:${libs.versions.compose.multiplatform.stable.get()}") {
            because("aboutlibraries-compose-m3 transitively pulls a beta artifact, pre-release artifacts are not allowed")
        }
        implementation("org.jetbrains.compose.ui:ui-backhandler:${libs.versions.compose.multiplatform.stable.get()}") {
            because("aboutlibraries-compose-m3 transitively pulls a beta artifact, pre-release artifacts are not allowed")
        }
    }

    coreLibraryDesugaring(libs.android.desugar.jdk.libs)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.androidx.ui.test.manifest)
    testImplementation(libs.room.testing)
    testImplementation(libs.mockwebserver3)
    testImplementation(libs.okhttp.tls)
    testImplementation(testFixtures(project(":core")))
}
