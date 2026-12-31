pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "bloodshot-studio"
// core: films, edit history and AI tools, without Android. render: the engine in worker processes.
// ai: talking to AIs, without Android. app: the studio. m0: the feasibility test app.
include(":core", ":ai", ":render", ":app", ":m0")
