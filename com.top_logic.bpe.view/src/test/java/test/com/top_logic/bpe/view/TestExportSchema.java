/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.view;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.junit.Assume;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.bpe.bpml.TestWorkflowUpdate;
import test.com.top_logic.bpe.bpml.WorkflowUpdateCheck;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.bpe.bpml.exporter.BPMLExporter;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Test that the files written by {@link BPMLExporter} are valid according to the XML schema of
 * BPMN 2.0.
 *
 * <p>
 * The schema is part of the NPM package <code>bpmn-moddle</code>, which the diagram editor of this
 * module uses. The build of this module installs it.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestExportSchema extends BasicTestCase {

	private static final File SCHEMA = new File("node_modules/bpmn-moddle/resources/bpmn/xsd/BPMN20.xsd");

	private static final String FIXTURES = "fixtures/all-elements.bpmn.xml";

	private Schema _schema;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		Assume.assumeTrue("The NPM packages of the module are not installed.", SCHEMA.exists());
		_schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).newSchema(SCHEMA);
	}

	public void testExports() throws Exception {
		List<String> problems = new ArrayList<>();
		int cnt = 0;
		for (Map.Entry<String, byte[]> file : fixtures()) {
			Collaboration workflow =
				WorkflowUpdateCheck.importWorkflow(BinaryDataFactory.createBinaryData(file.getValue()));
			validate(file.getKey() + " (file)", WorkflowUpdateCheck.xml(workflow), problems);
			validate(file.getKey() + " (diagram)", WorkflowUpdateCheck.diagram(workflow), problems);
			cnt++;
		}
		assertTrue(problems.size() + " problems:\n" + String.join("\n", problems), problems.isEmpty());
		assertTrue(cnt > 20);
	}

	private void validate(String name, String xml, List<String> problems) throws SAXException, IOException {
		Validator validator = _schema.newValidator();
		validator.setErrorHandler(new ErrorHandler() {
			@Override
			public void warning(SAXParseException ex) {
				error(ex);
			}

			@Override
			public void fatalError(SAXParseException ex) {
				error(ex);
			}

			@Override
			public void error(SAXParseException ex) {
				problems.add(name + ": " + ex.getMessage());
			}
		});
		validator.validate(new StreamSource(new StringReader(xml)));
	}

	/** The workflow definitions in the test classes of the module with the exporter. */
	private static List<Map.Entry<String, byte[]>> fixtures() throws Exception {
		URI location = TestWorkflowUpdate.class.getResource(FIXTURES).toURI();
		if (!"jar".equals(location.getScheme())) {
			return readAll(Path.of(location).getParent());
		}
		try (FileSystem jar = FileSystems.newFileSystem(location, Map.of())) {
			return readAll(Path.of(location).getParent());
		}
	}

	private static List<Map.Entry<String, byte[]>> readAll(Path directory) throws IOException {
		List<Map.Entry<String, byte[]>> result = new ArrayList<>();
		try (Stream<Path> files = Files.list(directory)) {
			for (Path file : files.filter(f -> f.toString().matches(".*\\.(bpmn|bpml|bpmn\\.xml|bpml\\.xml)")).sorted()
				.toList()) {
				result.add(Map.entry(file.getFileName().toString(), Files.readAllBytes(file)));
			}
		}
		return result;
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestExportSchema.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
