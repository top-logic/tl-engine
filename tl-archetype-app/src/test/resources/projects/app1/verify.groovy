// Checks that the generated project contains exactly the files of the application with ui=react.
// The archetype integration test generates the project into the folder "project" of the test.
def project = new File(basedir, "project/my-app");
def expected = [
	".gitignore": true,
	"src/main/webapp/WEB-INF/web.xml": true,
	"deploy": true,
	"src/main/deb": true,
	"src/main/docker": true,
	"local.conf.xml.template": true,
	".mvn/jvm.config": true,
	"src/main/java/META-INF/web-fragment.xml": false,
	"src/main/webapp/WEB-INF/model": true,
	"src/main/webapp/WEB-INF/kbase": true,
	"src/main/webapp/WEB-INF/views/app.view.xml": true,
	"src/main/webapp/WEB-INF/layouts": false,
	"bin/launch/Start My App.launch": true,
	"bin/launch/Setup My App.launch": true,
	"bin/launch/Layout Inline Selected.launch": false,
	"src/main/webapp/WEB-INF/autoconf/com.top_logic.ai.core.security.AiToolAccessService.config.xml": true
];
expected.each { path, present ->
	def file = new File(project, path);
	if (file.exists() != present) {
		throw new AssertionError((present ? "Missing " : "Unexpected ") + file);
	}
}

// The child elements of a DOM element with the given name.
def children = { element, name ->
	def nodes = element == null ? [] : (0..<element.childNodes.length).collect { element.childNodes.item(it) };
	nodes.findAll { it.nodeType == org.w3c.dom.Node.ELEMENT_NODE && (name == null || it.nodeName == name) }
};
def child = { element, name -> children(element, name).find { true } };
def text = { element, name -> def c = child(element, name); c == null ? "" : c.textContent.trim() };

def pom = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
	.parse(new File(project, "pom.xml")).documentElement;
if (text(pom, "packaging") != "tl-app") {
	throw new AssertionError("Expected packaging tl-app, found '" + text(pom, "packaging") + "'.");
}
if (child(pom, "parent") != null) {
	throw new AssertionError("Unexpected parent in " + project + "/pom.xml.");
}
def dependencies = children(child(pom, "dependencies"), "dependency").collect { text(it, "artifactId") } as Set;
def expectedDependencies = [
	"tl-starter-react": true,
	"tl-starter-classic": false,
	"tl-layout-view-selfservice": true,
	"tl-layout-react-chartjs": true,
	"tl-bpe-view": true,
	"tl-bpe-app": false,
	"tl-starter-ai": true,
	"tl-chat-classic": false,
	"tl-starter-ai-search": true,
	"tl-security-auth-pac4j": true,
	"tl-service-openapi-client": true,
	"tl-service-openapi-server": true,
	"tl-layout-scripting-template": false
];
expectedDependencies.each { artifactId, present ->
	if (dependencies.contains(artifactId) != present) {
		throw new AssertionError((present ? "Missing" : "Unexpected") + " dependency " + artifactId + " in " + project + "/pom.xml.");
	}
}
def buildPlugins = children(child(child(pom, "build"), "plugins"), "plugin").collect { text(it, "artifactId") };
if (buildPlugins != ["tl-maven-plugin"]) {
	throw new AssertionError("Expected only the build plugin tl-maven-plugin, found " + buildPlugins + ".");
}
def metaConf = new File(project, "src/main/webapp/WEB-INF/conf/metaConf.txt").readLines()*.trim();
if (metaConf != ["db-default.xml", "top-logic.singleBranch.config.xml", "pac4j-generic.xml", "myapp.conf.xml"]) {
	throw new AssertionError("Unexpected metaConf.txt " + metaConf + ".");
}
// With useAI=true, the sidebar of the React UI leads to the Albert page of tl-chat.
def appView = new File(project, "src/main/webapp/WEB-INF/views/app.view.xml").text;
if (!appView.contains('<view-ref view="tl-chat/albert.view.xml"/>')) {
	throw new AssertionError("Missing the Albert page in the sidebar of " + project + "/src/main/webapp/WEB-INF/views/app.view.xml.");
}

// The artifact IDs of all dependencies the build resolved, transitive ones included (written by
// the goal dependency:list into target/dependencies.txt).
def resolved = new File(project, "target/dependencies.txt").readLines()
	.collect { (it =~ /^\s+[^:\s]+:([^:\s]+):/) }
	.findAll { it.find() }
	.collect { it.group(1) } as Set;
if (resolved.isEmpty()) {
	throw new AssertionError("No resolved dependencies found in " + project + "/target/dependencies.txt.");
}
// Modules that exist only for the classic UI and must not reach a React-only application.
def classicOnly = [
	"tl-layout-wysiwyg",
	"tl-model-wysiwyg",
	"tl-monitoring",
	"ext-com-ckeditor",
	"tl-chart-chartjs",
	"ext-org-chartjs",
	"tl-ai-classic",
	"tl-chat-classic",
	"tl-core-classic",
	"tl-element-classic",
	"tl-model-search-classic",
	"tl-layout-codeedit",
	"ext-io-c9-ace",
	"tl-reporting-flex",
	"tl-bpe-classic",
	"tl-bpe-app",
	"tl-bpe-modeler",
	"tl-addons-loginmessages",
	"tl-xio-classic",
	"tl-contact-classic",
	"tl-kafka-classic",
	"tl-mail-classic",
	"tl-search-classic",
	"tl-security-captcha-classic",
	"tl-service-openapi-common-classic",
	"tl-service-openapi-client-classic",
	"tl-service-openapi-server-classic"
];
def leaked = classicOnly.findAll { resolved.contains(it) };
if (!leaked.isEmpty()) {
	throw new AssertionError("Classic UI modules " + leaked + " in the dependencies of the React-only application " + project + ".");
}

// The license of the POM, the header of the source files and the header checked by the tests fit the edition.
def normalize = { it.readLines()*.trim().findAll { line -> !line.isEmpty() } };
def license = text(child(child(pom, "licenses"), "license"), "name");
if (license != "AGPL-3.0-only") {
	throw new AssertionError("Expected license AGPL-3.0-only, found '" + license + "' in " + project + "/pom.xml.");
}
def year = java.time.Year.now().toString();
def testApp = new File(project, "src/test/java/com/foo/bar/myapp/TestApp.java").getText("UTF-8");
def sourceHeader = normalize(testApp.substring(testApp.indexOf("/*") + 2, testApp.indexOf("*/")))
	.collect { it.replaceFirst(/^\*\s*/, "") }.findAll { !it.isEmpty() };
def expectedHeader = [
	"SPDX-FileCopyrightText: {year} (c) My Company",
	"SPDX-License-Identifier: AGPL-3.0-only"
];
if (sourceHeader != expectedHeader.collect { it.replace("{year}", year) }) {
	throw new AssertionError("Unexpected copyright header " + sourceHeader + " in TestApp.java of " + project + ".");
}
def testConfig = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
	.parse(new File(project, "src/test/webapp/WEB-INF/conf/myapp.test.config.xml")).documentElement;
def headers = testConfig.getElementsByTagName("copyright-header");
if (headers.length != 1 || normalize(headers.item(0).textContent) != expectedHeader) {
	throw new AssertionError("Unexpected copyright-header in the test configuration of " + project + ".");
}
if (testConfig.getElementsByTagName("copyright-pattern").length != 0) {
	throw new AssertionError("Unexpected copyright-pattern in the test configuration of " + project + ".");
}

// No generated file reserves all rights in an application under an open source license.
["src", "deploy", "bin", ".settings", ".mvn"].collect { new File(project, it) }.findAll { it.isDirectory() }.each { dir ->
	dir.eachFileRecurse(groovy.io.FileType.FILES) { file ->
		if (file.getText("ISO-8859-1").toLowerCase().contains("all rights reserved")) {
			throw new AssertionError("Unexpected 'All Rights Reserved' in " + file + ".");
		}
	}
}
project.eachFile(groovy.io.FileType.FILES) { file ->
	if (file.getText("ISO-8859-1").toLowerCase().contains("all rights reserved")) {
		throw new AssertionError("Unexpected 'All Rights Reserved' in " + file + ".");
	}
}
