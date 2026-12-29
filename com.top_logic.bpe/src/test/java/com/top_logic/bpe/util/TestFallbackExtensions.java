/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.util;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.exporter.BPMLExporter;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.Task;
import com.top_logic.bpe.bpml.model.UserTask;
import com.top_logic.bpe.bpml.model.annotation.BPMLExtension;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test that a value an extension attribute inherits stays inherited when a workflow is copied,
 * exported, imported and updated, whatever the order is in which the attribute and its storage
 * attribute are declared.
 */
@SuppressWarnings("javadoc")
public class TestFallbackExtensions extends BasicTestCase {

	private static final String TASK_TYPE = "tl.bpe.bpml:Task";

	/** Name of a task of a new workflow. */
	private static final String TASK_NAME = "Create";

	private static final String STORAGE = "Storage";

	private static final String FALLBACK = "Fallback";

	/** Declared after its storage attribute. */
	private static final String FIRST = "first";

	/** Declared before its storage attribute. */
	private static final String LAST = "last";

	private static final List<String> TEXTS = List.of(FIRST, LAST);

	private Transaction _tx;

	private Collaboration _inheriting;

	private Collaboration _explicit;

	/** The model is changed in a transaction that is not committed. */
	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_tx = PersistencyLayer.getKnowledgeBase().beginTransaction();

		addText(FIRST + STORAGE);
		addFallbackText(FIRST);
		addText(FIRST + FALLBACK);
		addFallbackText(LAST);
		addText(LAST + STORAGE);
		addText(LAST + FALLBACK);

		_inheriting = create(null);
		_explicit = create("own");
		assertValues(null, _inheriting);
		assertValues("own", _explicit);
	}

	@Override
	protected void tearDown() throws Exception {
		_inheriting = null;
		_explicit = null;
		_tx.rollback();
		super.tearDown();
	}

	public void testCopy() {
		assertValues(null, BPMLDefinitions.copyCollaboration(_inheriting, "copy"));
		assertValues("own", BPMLDefinitions.copyCollaboration(_explicit, "copy"));
	}

	public void testExportImport() {
		assertValues(null, BPMLDefinitions.importCollaboration(BPMLDefinitions.export(_inheriting, true)));
		assertValues("own", BPMLDefinitions.importCollaboration(BPMLDefinitions.export(_explicit, true)));
	}

	/**
	 * A diagram that names an attribute together with its storage attribute may give the value the
	 * attribute inherits.
	 */
	public void testImportValueInForce() throws XMLStreamException {
		String xml = xml(_inheriting, true);
		for (String text : TEXTS) {
			String withValue = xml.replaceFirst(":" + text + "/>", ":" + text + " value=\"inherited\"/>");
			assertFalse(withValue.equals(xml));
			xml = withValue;
		}
		assertValues(null, BPMLDefinitions.importCollaboration(
			BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml", "x.bpmn")));
	}

	/**
	 * An update with extensions takes over the values of the other workflow.
	 */
	public void testUpdate() {
		Collaboration target = create("other");
		BPMLDefinitions.updateCollaboration(target, BPMLDefinitions.export(_inheriting, true), true);
		assertValues(null, target);

		BPMLDefinitions.updateCollaboration(target, BPMLDefinitions.export(_explicit, true), true);
		assertValues("own", target);
	}

	/**
	 * A task replaced by one of another type gives its extensions to the new one.
	 */
	public void testReplaceTask() throws XMLStreamException {
		for (Collaboration collaboration : List.of(_inheriting, _explicit)) {
			String replaced = xml(collaboration, false).replace("manualTask", "userTask");
			BPMLDefinitions.updateFromDiagram(collaboration, replaced);
			assertTrue(task(collaboration) instanceof UserTask);
		}
		assertValues(null, _inheriting);
		assertValues("own", _explicit);
	}

	private static Collaboration create(String explicitValue) {
		Collaboration result = BPMLDefinitions.createCollaboration("workflow");
		Task task = task(result);
		for (String text : TEXTS) {
			task.tUpdateByName(text + FALLBACK, "inherited");
			task.tUpdateByName(text, explicitValue);
		}
		return result;
	}

	private static void assertValues(String explicitValue, Collaboration collaboration) {
		Task task = task(collaboration);
		for (String text : TEXTS) {
			assertEquals(text, "inherited", task.tValueByName(text + FALLBACK));
			assertEquals(text, explicitValue, task.tValueByName(text + STORAGE));
			assertEquals(text, explicitValue == null ? "inherited" : explicitValue, task.tValueByName(text));
		}
	}

	private static Task task(Collaboration collaboration) {
		for (Participant participant : collaboration.getParticipants()) {
			for (Node node : participant.getProcess().getNodes()) {
				if (node instanceof Task task && TASK_NAME.equals(task.getName())) {
					return task;
				}
			}
		}
		throw new AssertionError("No task.");
	}

	private static String xml(Collaboration collaboration, boolean extensions) throws XMLStreamException {
		StringWriter buffer = new StringWriter();
		XMLStreamWriter out = XMLStreamUtil.getDefaultOutputFactory().createXMLStreamWriter(buffer);
		new BPMLExporter(out, extensions).exportBPML(collaboration);
		out.flush();
		return buffer.toString();
	}

	private static void addFallbackText(String name) {
		AttributeWithFallbackStorage.Config<?> config =
			TypedConfiguration.newConfigItem(AttributeWithFallbackStorage.Config.class);
		config.update(config.descriptor().getProperty(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE),
			name + STORAGE);
		config.update(config.descriptor().getProperty(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE),
			name + FALLBACK);
		TLStorage storage = TypedConfiguration.newConfigItem(TLStorage.class);
		storage.setImplementation(config);
		addText(name).setAnnotation(storage);
	}

	private static TLStructuredTypePart addText(String name) {
		TLProperty result = TLModelUtil.addProperty((TLClass) TLModelUtil.findType(TASK_TYPE), name,
			TLModelUtil.findType("tl.core:String"));
		result.setAnnotation(TypedConfiguration.newConfigItem(BPMLExtension.class));
		return result;
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestFallbackExtensions.class), TypeIndex.Module.INSTANCE));
	}

}
