pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MBTube"
// SmartTube's own code, untouched in smarttube/, with build files that suit today's tools.
include(":smarttube:commonsio", ":smarttube:j2v8", ":smarttube:sharedutils", ":smarttube:interfaces", ":smarttube:youtubeapi")
listOf("commonsio", "j2v8", "sharedutils", "interfaces", "youtubeapi").forEach { project(":smarttube:$it").projectDir = file("smarttube-build/$it") }
include(":core", ":app")
