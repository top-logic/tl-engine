// Check shared by the verify.groovy scripts of the test projects: The license of the POM, the header of the
// source files and the header checked by the tests fit the edition the project is generated with.
return { File project, String packagePath, String projectName, boolean professional ->
	def expectedLicense = professional ? "BOS-TopLogic-1.0" : "AGPL-3.0-only";
	def expectedHeader = professional ? ["Copyright (c) {year} My Company. All Rights Reserved"] : [
		"SPDX-FileCopyrightText: {year} (c) My Company",
		"SPDX-License-Identifier: AGPL-3.0-only"
	];

	def parse = { path ->
		javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(project, path)).documentElement
	};
	def lines = { text -> text.readLines()*.trim().findAll { !it.isEmpty() } };

	def licenses = parse("pom.xml").getElementsByTagName("license");
	def license = licenses.length != 1 ? null : licenses.item(0).getElementsByTagName("name").item(0).textContent.trim();
	if (license != expectedLicense) {
		throw new AssertionError("Expected license " + expectedLicense + ", found '" + license + "' in " + project + "/pom.xml.");
	}

	def testApp = new File(project, "src/test/java/" + packagePath + "/TestApp.java").getText("UTF-8");
	def sourceHeader = lines(testApp.substring(testApp.indexOf("/*") + 2, testApp.indexOf("*/")))
		.collect { it.replaceFirst(/^\*\s*/, "") }.findAll { !it.isEmpty() };
	def year = java.time.Year.now().toString();
	if (sourceHeader != expectedHeader.collect { it.replace("{year}", year) }) {
		throw new AssertionError("Unexpected copyright header " + sourceHeader + " in TestApp.java of " + project + ".");
	}

	def testConfig = parse("src/test/webapp/WEB-INF/conf/" + projectName + ".test.config.xml");
	def headers = testConfig.getElementsByTagName("copyright-header");
	if (headers.length != 1 || lines(headers.item(0).textContent) != expectedHeader) {
		throw new AssertionError("Unexpected copyright-header in the test configuration of " + project + ".");
	}
	if (testConfig.getElementsByTagName("copyright-pattern").length != 0) {
		throw new AssertionError("Unexpected copyright-pattern in the test configuration of " + project + ".");
	}

	// No generated file reserves all rights in an application under an open source license.
	if (!professional) {
		def check = { file ->
			if (file.getText("ISO-8859-1").toLowerCase().contains("all rights reserved")) {
				throw new AssertionError("Unexpected 'All Rights Reserved' in " + file + ".");
			}
		};
		project.eachFile(groovy.io.FileType.FILES, check);
		["src", "deploy", "bin", ".settings", ".mvn"].collect { new File(project, it) }.findAll { it.isDirectory() }.each {
			it.eachFileRecurse(groovy.io.FileType.FILES, check)
		};
	}

	// The result of a verify.groovy ending with this check: null is success.
	return null;
};
