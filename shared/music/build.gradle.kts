import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.openapi.generator)
}

android {
    namespace = "com.pxr.cymatic.music"
    buildFeatures.compose = false
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    sourceSets.named("debug") {
        kotlin.directories += "build/generated/ksp/debug/kotlin"
    }
    sourceSets.named("release") {
        kotlin.directories += "build/generated/ksp/release/kotlin"
    }
    sourceSets.named("main") {
        kotlin.directories += "build/generated/openapi/src/main/kotlin"
    }
}

val generateAudioStreamContract by tasks.registering(GenerateTask::class) {
    generatorName.set("kotlin")
    inputSpec.set(rootProject.file("contracts/audiostream/v1/openapi.json").absolutePath)
    outputDir.set(layout.buildDirectory.dir("generated/openapi").map { it.asFile.absolutePath })
    packageName.set("com.pxr.cymatic.sync.contract")
    modelPackage.set("com.pxr.cymatic.sync.contract.model")
    library.set("jvm-okhttp4")
    typeMappings.set(mapOf("number" to "kotlin.Double"))
    cleanupOutput.set(true)
    configOptions.set(
        mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "dateLibrary" to "string",
            "enumPropertyNaming" to "UPPERCASE",
            "omitGradleWrapper" to "true",
        )
    )
    globalProperties.set(
        mapOf(
            "models" to "",
            "modelDocs" to "false",
            "modelTests" to "false",
        )
    )
    doLast {
        val modelDir = file(
            layout.buildDirectory.dir("generated/openapi/src/main/kotlin/com/pxr/cymatic/sync/contract/model")
        )
        listOf(
            "Audiopagination.kt",
            "Audiorandom.kt",
            "Audiosearch.kt",
            "AudiosearchSuggestions.kt",
            "Audioupload.kt",
            "Playlistcreate.kt",
            "Playlistupdate.kt",
            "RadioembeddingsQuery.kt",
            "Radioquery.kt",
        ).forEach { File(modelDir, it).delete() }
    }
}

tasks.configureEach {
    if (name.contains("Kotlin", ignoreCase = true) && name != generateAudioStreamContract.name) {
        dependsOn(generateAudioStreamContract)
    }
}

dependencies {
    implementation(project(":shared:usb"))
    implementation(project(":shared:peq"))
    implementation(project(":shared:flac"))
    implementation(project(":shared:alac"))
    implementation(project(":shared:dsd"))
    configurations.configureEach {
        exclude(group = "com.intellij", module = "annotations")
    }

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.inspector)
    api(libs.androidx.media3.common)
    implementation(libs.androidx.media3.datasource)
    api(libs.androidx.media3.session)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.orgjson)
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
