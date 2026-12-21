/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.document;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.document.DocumentFormat;
import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.presentation.model.DescriptionReader;
import com.top_logic.util.model.ModelService;

/**
 * Keeps the reference the agent writes document scripts with honest: every example of the skill
 * <code>tl-design-script-document</code> and of the description of <code>createDocument</code> makes
 * a file, and the skill names every element type a slide takes.
 */
public class TestScriptDocumentReference extends BasicTestCase {

	/** The configuration holding the skill. */
	private static final String CONFIG = "src/main/webapp/WEB-INF/conf/tl-ai-core.conf.config.xml";

	private static final String SKILL = "tl-design-script-document";

	/** An example block of the skill. */
	private static final Pattern EXAMPLE = Pattern.compile("```tlscript\\n(.*?)\\n```", Pattern.DOTALL);

	/** The element type that cannot be written in an example: its data is a binary value. */
	private static final String IMAGE = "image";

	public void testEveryExampleOfTheSkillMakesAFile() throws Exception {
		List<String> examples = examples(skillContent());
		assertTrue("The skill has examples.", examples.size() >= 3);
		for (String example : examples) {
			BinaryData file = generate(example);
			assertNotNull("No file of: " + example, file);
		}
	}

	public void testTheExampleOfTheToolDescriptionMakesADeck() {
		BinaryData file = generate(DocumentTools.SCRIPT_EXAMPLE);

		assertEquals("pptx", DocumentFormat.ofFile(file).name());
		String described = DocumentTools.describe(file);
		assertTrue(described, described.contains("'" + file.getName() + "'"));
		assertTrue(described, described.contains("(pptx, "));
		assertTrue(described, described.contains(file.getSize() + " bytes"));
	}

	public void testTheSkillNamesEveryElementType() throws Exception {
		String content = skillContent();
		for (String type : DescriptionReader.elementTypes()) {
			assertTrue("The skill does not describe the element type '" + type + "'.",
				content.contains("`" + type + "`"));
		}
		assertTrue(DescriptionReader.elementTypes().contains(IMAGE));
	}

	private static BinaryData generate(String script) {
		return GeneratedDocuments.prepare(DocumentKind.scriptClassifier(), script).file();
	}

	private static List<String> examples(String content) {
		List<String> result = new ArrayList<>();
		Matcher matcher = EXAMPLE.matcher(content);
		while (matcher.find()) {
			result.add(matcher.group(1));
		}
		return result;
	}

	private static String skillContent() throws Exception {
		org.w3c.dom.Document config =
			DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(CONFIG));
		NodeList skills = config.getElementsByTagName("skill");
		for (int n = 0; n < skills.getLength(); n++) {
			Element skill = (Element) skills.item(n);
			if (SKILL.equals(skill.getAttribute("name"))) {
				NodeList content = skill.getElementsByTagName("content");
				if (content.getLength() == 1) {
					return content.item(0).getTextContent();
				}
			}
		}
		fail("No skill '" + SKILL + "' with content in " + CONFIG + ".");
		return null;
	}

	/**
	 * The model and the accounts an example reads.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestScriptDocumentReference.class),
				ModelService.Module.INSTANCE));
	}

}
