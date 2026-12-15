rootProject.name = "less-intellij"

include("less-ai-plugin", "less-middle-plugin", "less-monorepo-plugin")

// iForge needs iforge-core (a Maven build in the sibling repo) installed to ~/.m2; skipped when ../iforge is absent (e.g. CI).
if (file("../iforge").isDirectory) include("less-iforge-plugin")
