def properties = request.getProperties();
def ui = properties.getProperty("ui");
def useAI = properties.getProperty("useAI");
def useAISearch = properties.getProperty("useAISearch");
def moduleType = properties.getProperty("moduleType");

def uiValues = ["react", "classic", "both"];
if (!uiValues.contains(ui)) {
	throw new IllegalArgumentException("Invalid value ui=" + ui + ", expected one of " + uiValues.join(", ") + ".");
}
def moduleTypes = ["app", "fragment"];
if (!moduleTypes.contains(moduleType)) {
	throw new IllegalArgumentException("Invalid value moduleType=" + moduleType + ", expected one of " + moduleTypes.join(", ") + ".");
}
if (useAISearch == "true" && useAI != "true") {
	throw new IllegalArgumentException("The AI search is a part of the AI support, use useAI=true (or useAISearch=false).");
}

def copyrightHolder = properties.getProperty("CopyrightHolder");
def professional = properties.getProperty("ProfessionalEdition");
def editions = ["true", "false"];
if (!editions.contains(professional)) {
	throw new IllegalArgumentException("Invalid value ProfessionalEdition=" + professional + ", expected one of " + editions.join(", ") + ".");
}

def projectDir = new File(request.outputDirectory, request.getArtifactId());

def remove = { path ->
	def file = new File(projectDir, path);
	if (file.isDirectory()) {
		file.deleteDir();
	} else {
		file.delete();
	}
};

// The template contains the files of all user interfaces; those not belonging to the chosen one are removed.
def uiSpecific = [
	"react": [
		"src/main/webapp/WEB-INF/views",
	],
	"classic": [
		"src/main/webapp/WEB-INF/layouts",
		"bin/launch/Layout Inline Selected.launch",
	],
];
uiSpecific.each { owner, paths ->
	if (ui != owner && ui != "both") {
		paths.each(remove);
	}
}

// The template is an application; a fragment has no deployment, no start configuration and no shell of its own.
def appOnly = [
	"src/main/webapp/WEB-INF/web.xml",
	"src/main/webapp/WEB-INF/views/app.view.xml",
	"deploy",
	"src/main/deb",
	"src/main/docker",
	"local.conf.xml.template",
	".mvn/jvm.config",
	"bin/launch/Start " + properties.getProperty("DisplayName") + ".launch",
	"bin/launch/Setup " + properties.getProperty("DisplayName") + ".launch",
];
def fragmentOnly = [
	"src/main/java/META-INF/web-fragment.xml",
];
(moduleType == "fragment" ? appOnly : fragmentOnly).each(remove);

// The template of the policy what the assistant Albert can do per role: for an application with the AI agents only.
def aiPolicy = "src/main/webapp/WEB-INF/autoconf/com.top_logic.ai.core.security.AiToolAccessService.config.xml";
if (useAI != "true" || moduleType == "fragment") {
	remove(aiPolicy);
}

// The Maven configuration directory holds the JVM options starting the application only.
def mvnDir = new File(projectDir, ".mvn");
if (mvnDir.isDirectory() && mvnDir.list().length == 0) {
	mvnDir.delete();
}

def createDocker = new File(projectDir, "src/main/docker/createDocker.sh");
if (createDocker.isFile()) {
	createDocker.setExecutable(true, false);
}

// The templates know no date: the year of the copyright header is filled in here.
def testApp = new File(projectDir, "src/test/java/" + properties.getProperty("packagePath") + "/TestApp.java");
testApp.setText(testApp.getText("UTF-8").replace("{year}", java.time.Year.now().toString()), "UTF-8");

def license = professional == "true" ? "BOS-TopLogic-1.0 (TopLogic Professional Edition)" : "AGPL-3.0-only (TopLogic OpenSource Edition)";
println "License of the project: " + license + ", copyright holder: " + copyrightHolder + ".";
println "For the other edition, generate the project with -DProfessionalEdition=" + (professional != "true") + ", for another holder with -DCopyrightHolder=...";
