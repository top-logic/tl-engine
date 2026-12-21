/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.binary.BinaryDataSourceProxy;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.InitialDataSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.AttributeValueConf;
import com.top_logic.model.instance.importer.schema.ObjectConf;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Tests of {@link DataFolderInstances}.
 *
 * <p>
 * These tests drive the round-trip of export and {@link XMLInstanceImporter}
 * behind "Apply to development environment" and "Reset from development environment" without the
 * files of the source tree.
 * </p>
 *
 * <p>
 * Two agents of the same name cannot be committed, see {@link TestUniqueAgentSkillName}. That a
 * re-import deletes <em>every</em> object of a name, not just the first, is covered by
 * {@link TestNameBasedInstanceResolver} on a type that permits duplicate names.
 * </p>
 */
public class TestDataFolderInstances extends BasicTestCase {

	private static final String AGENT_KIND = "tl.ai.core:Agent";

	private static final String FILE_NAME = "agents.objects.xml";

	private static final String OLD_CONTENT = "<objects/>";

	/**
	 * A normal export/import round-trip restores the committed values and discards runtime edits.
	 */
	public void testRoundTripRestoresCommittedValues() throws Exception {
		TlAiCoreFactory factory = TlAiCoreFactory.getInstance();
		try (Transaction tx = kb().beginTransaction()) {
			createAgent(factory, "Alpha", "committed description");
			tx.commit();
		}

		BinaryData exported = exportAgents();

		try (Transaction tx = kb().beginTransaction()) {
			findAgent("Alpha").tUpdate(descriptionAttr(), "runtime edit");
			tx.commit();
		}

		try (Transaction tx = kb().beginTransaction()) {
			importAgents(exported);
			tx.commit();
		}

		TLObject reimported = findAgent("Alpha");
		assertNotNull("Agent must exist after re-import.", reimported);
		assertEquals("Runtime edit must be discarded, committed value restored.",
			"committed description", reimported.tValueByName(Agent.DESCRIPTION_ATTR));
	}

	/**
	 * Reproduces the in-dev flake (root cause C): the importer deletes and recreates every matched
	 * instance, so an object held by the editor (the current selection) becomes a deleted object
	 * after import. Rendering such a selection is what makes the import look broken.
	 */
	public void testSelectedInstanceIsDeletedByReimport() throws Exception {
		TlAiCoreFactory factory = TlAiCoreFactory.getInstance();
		TLObject held;
		try (Transaction tx = kb().beginTransaction()) {
			held = createAgent(factory, "Beta", "d");
			tx.commit();
		}

		BinaryData exported = exportAgents();

		try (Transaction tx = kb().beginTransaction()) {
			importAgents(exported);
			tx.commit();
		}

		assertFalse("Re-import deletes and recreates the instance; the previously selected "
			+ "object is now invalid - the editor must not keep it selected.", held.tValid());
		assertNotNull("A fresh instance with the same name must exist.", findAgent("Beta"));
	}

	/**
	 * An agent of a specialization is restored with its type. An agent that is part of another object
	 * is not exported: it would lose its container when created anew.
	 */
	public void testSpecializations() throws Exception {
		TLClass special;
		TLObject contained;
		TLObject owner;
		try (Transaction tx = kb().beginTransaction()) {
			TLModule module = TlAiCoreFactory.getAgentType().getModule();
			special = TLModelUtil.addClass(module, "SpecialAgent");
			special.getGeneralizations().clear();
			special.getGeneralizations().add(TlAiCoreFactory.getAgentType());
			TLReference parts = TLModelUtil.addReference(special, "parts",
				TLModelUtil.addForwardReferenceEnd(special, "parts", TlAiCoreFactory.getAgentType(), true));
			parts.setMultiple(true);
			tx.commit();
		}
		try (Transaction tx = kb().beginTransaction()) {
			owner = createSpecial(special, "SpecialOwner");
			contained = createSpecial(special, "SpecialPart");
			owner.tUpdateByName("parts", List.of(contained));
			tx.commit();
		}
		assertSame(owner, contained.tContainer());

		BinaryData exported = exportAgents();
		ObjectsConf objects = XMLInstanceImporter.loadConfig(exported);
		List<String> names = objects.getObjects().stream().map(o -> ((ObjectConf) o).getGlobalId()).toList();
		assertTrue(names.toString(), names.contains("SpecialOwner"));
		assertFalse(names.toString(), names.contains("SpecialPart"));

		ModelService ms = ModelService.getInstance();
		DataFolderInstances.ImportOutcome outcome;
		try (Transaction tx = kb().beginTransaction()) {
			outcome = DataFolderInstances.runImport(objects, ms.getModel(), ms.getFactory());
			tx.commit();
		}
		assertFalse(outcome.problems().toString(), outcome.hasProblems());
		assertFalse(owner.tValid());
		assertSame(special, findAgent("SpecialOwner").tType());
	}

	private static TLObject createSpecial(TLClass type, String name) {
		TLObject result = ModelService.getInstance().getFactory().createObject(type);
		result.tUpdate(TlAiCoreFactory.getNameAgentAttr(), name);
		return result;
	}

	/**
	 * Regression for root cause F: a per-object failure during import must be observable, so the
	 * command can warn instead of reporting an unconditional success.
	 */
	public void testPartialImportIsDetected() throws Exception {
		ObjectsConf objects = TypedConfiguration.newConfigItem(ObjectsConf.class);

		// No globalId is set, so the importer creates the objects directly without consulting a
		// resolver: the valid object imports cleanly, the second one trips over an unknown attribute.
		ObjectConf good = TypedConfiguration.newConfigItem(ObjectConf.class);
		good.setId("good");
		good.setType(AGENT_KIND);
		addAttribute(good, "name", "Good");

		ObjectConf broken = TypedConfiguration.newConfigItem(ObjectConf.class);
		broken.setId("broken");
		broken.setType(AGENT_KIND);
		addAttribute(broken, "name", "Broken");
		addAttribute(broken, "noSuchAttribute", "boom");

		objects.getObjects().add(good);
		objects.getObjects().add(broken);

		ModelService ms = ModelService.getInstance();
		DataFolderInstances.ImportOutcome outcome;
		try (Transaction tx = kb().beginTransaction()) {
			outcome = DataFolderInstances.runImport(objects, ms.getModel(), ms.getFactory());
			tx.commit();
		}

		assertTrue("A failing per-object attribute must be reported as an import problem.",
			outcome.hasProblems());
		assertEquals("Both top-level objects are processed.", 2, outcome.totalCount());
		assertNotNull("The valid object must still be imported despite the sibling's problem.",
			findAgent("Good"));
	}

	/**
	 * The export writes the instances to the file in the source tree.
	 */
	public void testExportWritesFile() throws Exception {
		try (Transaction tx = kb().beginTransaction()) {
			createAgent(TlAiCoreFactory.getInstance(), "Gamma", "exported description");
			tx.commit();
		}

		String written = exportToFile(new DataFolderInstances(FILE_NAME), true);

		assertTrue(written, written.contains("exported description"));
	}

	/**
	 * An export that fails with any kind of exception reports the failure and keeps the file.
	 */
	public void testFailingExportKeepsFile() throws Exception {
		for (Exception failure : List.of(new IOException("Disk failure."), new IllegalStateException("Broken."))) {
			DataFolderInstances failing = new DataFolderInstances(FILE_NAME) {
				@Override
				BinaryDataSource export(TLClass type) {
					BinaryData empty = BinaryDataFactory.createBinaryData(new byte[0]);
					return new BinaryDataSourceProxy(empty) {
						@Override
						public void deliverTo(OutputStream out) throws IOException {
							out.write('<');
							if (failure instanceof IOException) {
								throw (IOException) failure;
							}
							throw (RuntimeException) failure;
						}
					};
				}
			};

			assertEquals(OLD_CONTENT, exportToFile(failing, false));
		}
	}

	/**
	 * Exports the agents to a source tree that contains the file already.
	 *
	 * @param expected
	 *        The expected result of the export.
	 * @return The content of the file after the export.
	 */
	private static String exportToFile(DataFolderInstances instances, boolean expected) throws IOException {
		File checkout = createdCleanTestDir(TestDataFolderInstances.class.getSimpleName());
		Path file = checkout.toPath().resolve(InitialDataSetup.DATA_PATH.substring(1) + FILE_NAME);
		Files.createDirectories(file.getParent());
		Files.writeString(file, OLD_CONTENT);

		FileManager before = FileManager.setInstance(new DefaultFileManager(checkout));
		try {
			assertEquals(expected, instances.exportInstances(TlAiCoreFactory.getAgentType()));
		} finally {
			FileManager.setInstance(before);
		}
		return Files.readString(file);
	}

	private static void addAttribute(ObjectConf obj, String name, String value) {
		AttributeValueConf attr = TypedConfiguration.newConfigItem(AttributeValueConf.class);
		attr.setName(name);
		attr.setValue(value);
		obj.getAttributes().add(attr);
	}

	private static BinaryData exportAgents() throws Exception {
		BinaryDataSource data = new DataFolderInstances(FILE_NAME).export(TlAiCoreFactory.getAgentType());
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		data.deliverTo(buffer);
		return BinaryDataFactory.createBinaryData(buffer.toByteArray());
	}

	private static void importAgents(BinaryData data) throws Exception {
		ObjectsConf objects = XMLInstanceImporter.loadConfig(data);
		ModelService ms = ModelService.getInstance();
		XMLInstanceImporter importer = new XMLInstanceImporter(ms.getModel(), ms.getFactory());
		importer.importInstances(objects);
	}

	private static Agent createAgent(TlAiCoreFactory factory, String name, String description) {
		Agent agent = factory.createAgent();
		agent.tUpdate(TlAiCoreFactory.getNameAgentAttr(), name);
		agent.tUpdate(descriptionAttr(), description);
		return agent;
	}

	private static com.top_logic.model.TLStructuredTypePart descriptionAttr() {
		return TlAiCoreFactory.getDescriptionAgentAttr();
	}

	private static TLObject findAgent(String name) {
		for (TLObject instance : allAgents()) {
			if (name.equals(instance.tValueByName(Agent.NAME_ATTR))) {
				return instance;
			}
		}
		return null;
	}

	private static List<TLObject> allAgents() {
		return MetaElementUtil.getAllInstancesOf(TlAiCoreFactory.getAgentType(), TLObject.class);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * Creates the test suite with the required service dependencies (KB + {@link ModelService}).
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestDataFolderInstances.class),
				ModelService.Module.INSTANCE));
	}
}
