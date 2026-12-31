pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "bloodshot-studio"
// core: films, edit history and AI tools, without Android. render: the engine in worker processes.
// app: the studio. m0: the feasibility test app.
include(":core", ":render", ":app", ":m0")
