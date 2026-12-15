/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.model.AgentFileFormat;
import com.top_logic.ai.core.tools.model.AgentFileListFormat;
import com.top_logic.ai.core.tools.model.InstanceBrowserTool;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.ai.core.tools.parameters.DeclaredParameters;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory.ScriptToolConfig;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.config.ConfigurationDescriptorConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of the files a tool takes by the identifier of an object: {@link ObjectFiles},
 * {@link TidResolver#resolveFile(String, ModelSecurity)} and the access policy of an
 * {@link AgentFile}, decided by the shipped role rules and grants.
 */
public class TestObjectFiles extends BasicTestCase {

	private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

	/** The declaration of a file parameter, with a description of its own. */
	private static final String FILE_PARAMETER = "<property name='file' type='" + BinaryData.class.getName()
		+ "'><label><en>Notes</en><tooltip><en>The notes.</en></tooltip></label><mandatory/></property>";

	private static Person owner;

	private static Person stranger;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("object-files-owner");
			stranger = TestPerson.createPerson("object-files-stranger");
		}
	}

	/** Runs each test with the security checks on, instead of bypassed for the system context. */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> withSecurityChecks(true, () -> {
			super.runTest();
			return null;
		});
	}

	/** The owner gets the file with its name, content type and content. */
	public void testOwnerGetsFile() throws IOException {
		BinaryData file = TidResolver.resolveFile(id(agentFile(text("Hello"), null)), rights(owner));

		assertEquals("notes.txt", file.getName());
		assertEquals("text/plain", file.getContentType());
		assertEquals("Hello", content(file));
	}

	/** The refusals of an account without access, of a missing file and of an unknown id are one. */
	public void testRefusalsAreIndistinguishable() {
		AgentFile deleted = agentFile(text("Hello"), null);
		String unknown = id(deleted);
		delete(deleted);
		assertFalse(deleted.tValid());

		AgentFile foreign = agentFile(text("Hello"), null);
		AgentFile empty = agentFile(null, null);
		AgentFile expired = agentFile(text("Hello"), new Date(System.currentTimeMillis() - 1));

		String expected = refusal(unknown, owner).replace(unknown, "ID");
		assertEquals(expected, refusal(unknown, stranger).replace(unknown, "ID"));
		assertEquals("Of another account.", expected, refusal(id(foreign), stranger).replace(id(foreign), "ID"));
		assertEquals("Without a file.", expected, refusal(id(empty), owner).replace(id(empty), "ID"));
		assertEquals("Expired.", expected, refusal(id(expired), owner).replace(id(expired), "ID"));
		assertEquals("An object that stands for no file.", withoutIds(refusal(id(owner), owner)),
			withoutIds(refusal(id(stranger), owner)));
	}

	/** An expired file does not exist for any tool, a file that expires later does. */
	public void testExpiredFileIsUnknownToEveryTool() {
		AgentFile valid = agentFile(text("Hello"), new Date(System.currentTimeMillis() + 3600000));
		assertSame(valid, TidResolver.resolve(id(valid), rights(owner)));
		assertNotNull(TidResolver.resolveFile(id(valid), rights(owner)));

		AgentFile expired = agentFile(text("Hello"), new Date(System.currentTimeMillis() - 1));
		for (ModelSecurity security : new ModelSecurity[] { rights(owner), ModelSecurity.UNCHECKED }) {
			assertRefused(() -> TidResolver.resolve(id(expired), security));
			assertRefused(() -> TidResolver.resolveDiscoverable(id(expired), security));
			assertRefused(() -> TidResolver.resolveFile(id(expired), security));
		}
	}

	/** A document stands for its stored file, or for its export to the default format. */
	public void testGeneratedDocument() throws IOException {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, "files");
		HistoryUtils.updateSessionRevision();
		GeneratedDocument script;
		GeneratedDocument markdown;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			script = GeneratedDocument.create(session, "Script", DocumentKind.scriptClassifier(),
				new DocumentContent("binary(name: \"notes.txt\", data: \"Made\")", text("Made")));
			markdown = GeneratedDocument.create(session, "Report", DocumentKind.markdownClassifier(),
				DocumentContent.text("# Title"));
			tx.commit();
		}

		BinaryData stored = TidResolver.resolveFile(id(script), rights(owner));
		assertEquals("notes.txt", stored.getName());
		assertEquals("Made", content(stored));

		BinaryData exported = TidResolver.resolveFile(id(markdown), rights(owner));
		assertTrue(exported.getName(), exported.getName().endsWith(".md"));
		assertTrue(content(exported).contains("# Title"));

		assertRefused(() -> TidResolver.resolveFile(id(script), rights(stranger)));
		assertRefused(() -> TidResolver.resolveFile(id(markdown), rights(stranger)));
	}

	/** A TL-Script tool with a file parameter gets the file of the run's principal, and no other. */
	public void testScriptToolReceivesFile() throws Exception {
		String id = id(agentFile(text("Hello"), null));
		Tool tool = scriptTool("binaryContentType($file) + \"|\" + binaryText($file)", FILE_PARAMETER);
		assertTrue(tool.schema().inputSchemaJson(),
			tool.schema().inputSchemaJson().contains("carrying the file"));

		ToolResult result = execute(tool, id, owner);
		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("text/plain"));
		assertTrue(result.text(), result.text().contains("|Hello"));

		ToolResult refused = execute(tool, id, stranger);
		assertTrue(refused.text(), refused.failed());
		assertFalse(refused.text(), refused.text().contains("Hello"));
		assertTrue(refused.text(), refused.text().contains(id));
	}

	/**
	 * The schema of a file parameter asks for an identifier, also where the parameter has a
	 * description of its own, and the content of a file is refused.
	 */
	public void testFileParameterTakesIdOnly() throws Exception {
		Tool tool = scriptTool("binarySize($file)", FILE_PARAMETER);
		String schema = tool.schema().inputSchemaJson();
		assertTrue(schema, schema.contains("The notes."));
		assertTrue(schema, schema.contains("Pass the id, never the content of the file."));
		assertFalse(schema, schema.contains("base64"));

		ToolResult text = execute(tool, "SGVsbG8=", owner);
		assertTrue(text.text(), text.failed());
		ToolResult empty = execute(tool, "", owner);
		assertTrue(empty.text(), empty.failed());
		ToolResult object = execute(tool, Map.of("file",
			Map.of("name", "notes.txt", "content-type", "text/plain", "data", "SGVsbG8=")), owner);
		assertTrue(object.text(), object.failed());
		assertTrue(object.text(), object.text().contains("not its content"));
	}

	/** A mandatory file parameter that is not given is reported, an optional one is empty. */
	public void testMissingFile() throws Exception {
		ToolResult missing = execute(scriptTool("binarySize($file)", FILE_PARAMETER), Map.of(), owner);
		assertTrue(missing.text(), missing.failed());
		assertTrue(missing.text(), missing.text().contains("'file' is required"));

		ToolResult optional = execute(
			scriptTool("isEmpty($file)", "<property name='file' type='" + BinaryData.class.getName() + "'/>"),
			Map.of(), owner);
		assertFalse(optional.text(), optional.failed());
		assertTrue(optional.text(), optional.text().contains("true"));
	}

	/** A list parameter gets every file, and one file of another account refuses the call. */
	public void testScriptToolReceivesFiles() throws Exception {
		Tool tool = scriptTool("$files.map(f -> binaryText($f)).join(\"|\")", "<property name='files' type='"
			+ List.class.getName() + "' element-type='" + BinaryData.class.getName() + "'><mandatory/></property>");
		String schema = tool.schema().inputSchemaJson();
		assertTrue(schema, schema.contains("\"array\""));
		assertTrue(schema, schema.contains(AgentFileFormat.ID_DESCRIPTION));
		assertFalse(schema, schema.contains("base64"));

		String first = id(agentFile(text("First"), null));
		String second = id(agentFile(text("Second"), null));
		ToolResult result = execute(tool, Map.of("files", List.of(first, second)), owner);
		assertFalse(result.text(), result.failed());
		assertTrue(result.text(), result.text().contains("First|Second"));

		String foreign = id(agentFile(stranger, text("Foreign"), null));
		ToolResult refused = execute(tool, Map.of("files", List.of(first, foreign)), owner);
		assertTrue(refused.text(), refused.failed());
		assertTrue(refused.text(), refused.text().contains(foreign));
		assertFalse(refused.text(), refused.text().contains("First"));

		ToolResult content = execute(tool, Map.of("files", List.of(first, "SGVsbG8=")), owner);
		assertTrue(content.text(), content.failed());
	}

	/** Parameters given by a configuration type, directly or extended by a declaration. */
	public interface FileArguments extends ConfigurationItem {

		/** The file to work on. */
		BinaryData getFile();

		/** Further files. */
		@Format(AgentFileListFormat.class)
		List<BinaryData> getOthers();
	}

	/** The file parameters of a configuration type are read by identifier as well. */
	public void testFileParameterOfConfigurationType() throws Exception {
		ConfigurationDescriptorConfig extension = TypedConfiguration.newConfigItem(ConfigurationDescriptorConfig.class);
		extension.update(extension.descriptor().getProperty(ConfigurationDescriptorConfig.EXTENSION_NAME),
			new Class<?>[] { FileArguments.class });

		String id = id(agentFile(text("Hello"), null));
		for (DeclaredParameters parameters : List.of(
			DeclaredParameters.of(TypedConfiguration.getConfigurationDescriptor(FileArguments.class)),
			DeclaredParameters.of(extension))) {
			String schema = parameters.schemaJson();
			assertTrue(schema, schema.contains(AgentFileFormat.ID_DESCRIPTION));
			assertFalse(schema, schema.contains("base64"));

			Map<String, Object> values = parameters.bind(Map.of("file", id, "others", List.of(id, id)), rights(owner));
			assertEquals("Hello", content((BinaryData) values.get("file")));
			assertEquals(2, ((List<?>) values.get("others")).size());
			try {
				parameters.bind(Map.of("file", id), rights(stranger));
				fail("Expected a refusal.");
			} catch (DeclaredParameters.InvalidArguments ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains(id));
			}
		}
	}

	/**
	 * The owner may rename the file, but neither hand it over nor extend its time, and the upload
	 * address can be neither read nor set.
	 */
	public void testApplicationAttributesAreLocked() {
		AgentFile file = agentFile(text("Hello"), null);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			file.setUploadSecretHash(Secret.of(HASH));
			file.setUploadExpiresAt(new Date());
			tx.commit();
		}
		ModelSecurity rights = rights(owner);
		assertTrue(rights.canRead(file));
		assertTrue(rights.canWrite(file));
		assertTrue(rights.canWrite(file, part(file, AgentFile.NAME_ATTR)));
		for (String locked : new String[] { AgentFile.OWNER_ATTR, AgentFile.EXPIRES_AT_ATTR,
			AgentFile.UPLOAD_SECRET_HASH_ATTR, AgentFile.UPLOAD_EXPIRES_AT_ATTR }) {
			assertFalse(locked, rights.canWrite(file, part(file, locked)));
		}
		assertTrue(rights.canRead(file, part(file, AgentFile.EXPIRES_AT_ATTR)));
		assertFalse(rights.canRead(file, part(file, AgentFile.UPLOAD_SECRET_HASH_ATTR)));
		assertFalse(rights.canRead(file, part(file, AgentFile.UPLOAD_EXPIRES_AT_ATTR)));

		assertFalse(rights(stranger).canRead(file));
		assertFalse(rights(stranger).canWrite(file));

		String shown = new InstanceBrowserTool().getInstance(List.of(id(file)), Boolean.TRUE, context(owner));
		assertTrue(shown, shown.contains("notes.txt"));
		assertFalse(shown, shown.contains(AgentFile.UPLOAD_SECRET_HASH_ATTR));
		assertFalse(shown, shown.contains(AgentFile.UPLOAD_EXPIRES_AT_ATTR));
		assertFalse(shown, shown.contains(HASH));
	}

	/** Not even an administrator, for whom no rights are checked, is told the hash. */
	public void testHashIsConcealedFromAdministrator() {
		Person administrator = TestPerson.createPerson("object-files-admin");
		AgentFile file = agentFile(text("Hello"), null);
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			administrator.setAdmin(true);
			file.setUploadSecretHash(Secret.of(HASH));
			tx.commit();
		}

		String shown = new InstanceBrowserTool().getInstance(List.of(id(file)), Boolean.TRUE, context(administrator));
		assertTrue(shown, shown.contains("notes.txt"));
		assertFalse(shown, shown.contains(HASH));
	}

	/**
	 * A versioned object may refer to a file through an unversioned link table, and outlives it.
	 */
	public void testVersionedObjectRefersToFile() {
		AgentFile file = agentFile(text("Hello"), null);
		TLClass type = (TLClass) TLModelUtil.findType("test.objectedit:Delivery");
		TLObject delivery;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			delivery = ModelService.getInstance().getFactory().createObject(type);
			delivery.tUpdateByName("attachment", file);
			tx.commit();
		}
		assertTrue(((MOClass) delivery.tTable()).isVersioned());
		assertFalse(((MOClass) file.tTable()).isVersioned());
		assertSame(file, delivery.tValueByName("attachment"));

		delete(file);
		assertTrue(delivery.tValid());
		assertNull(delivery.tValueByName("attachment"));
	}

	private static Tool scriptTool(String body, String parameters) throws Exception {
		ScriptToolConfig config = TypedConfiguration.newConfigItem(ScriptToolConfig.class);
		config.setName("describeFile");
		config.setImplementation(ExprFormat.INSTANCE.getValue(ScriptToolConfig.IMPLEMENTATION, body));
		config.update(config.descriptor().getProperty(ScriptToolConfig.MODE), ToolMode.READ);
		ConfigurationReader reader = new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap(ScriptToolConfig.PARAMETERS,
				TypedConfiguration.getConfigurationDescriptor(ConfigurationDescriptorConfig.class)));
		reader.setSource(CharacterContents.newContent("<parameters>" + parameters + "</parameters>"));
		config.setParameters((ConfigurationDescriptorConfig) reader.read());

		ScriptToolFactory.Config factory = TypedConfiguration.newConfigItem(ScriptToolFactory.Config.class);
		factory.getTools().put(config.getName(), config);
		return new ScriptToolFactory(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, factory)
			.createTools().get(0);
	}

	private static ToolResult execute(Tool tool, String id, Person account) {
		return execute(tool, Map.of("file", id), account);
	}

	private static ToolResult execute(Tool tool, Map<String, Object> arguments, Person account) {
		return TLContextManager.<ToolResult, RuntimeException, RuntimeException> inPersonContext(account,
			() -> tool.execute(arguments, context(account)));
	}

	private static ToolContext context(Person account) {
		return new ToolContext(TopLogicSecurityContext.forRun(account, false), ApprovalCallback.AUTO_APPROVE,
			TransactionScope.NOOP);
	}

	private static AgentFile agentFile(BinaryData content, Date expiresAt) {
		return agentFile(owner, content, expiresAt);
	}

	private static AgentFile agentFile(Person account, BinaryData content, Date expiresAt) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			AgentFile result = AgentFile.create(account, "notes.txt", content, expiresAt);
			tx.commit();
			return result;
		}
	}

	private static void delete(TLObject object) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			object.tDelete();
			tx.commit();
		}
	}

	private static BinaryData text(String content) {
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), "text/plain",
			"notes.txt");
	}

	private static String content(BinaryData file) throws IOException {
		try (InputStream in = file.getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static TLStructuredTypePart part(TLObject object, String name) {
		return object.tType().getPartOrFail(name);
	}

	private static ModelSecurity rights(Person account) {
		return new ModelAccessRightsSecurity(account);
	}

	private static String id(TLObject object) {
		return ReadFilter.idOf(object);
	}

	private static String withoutIds(String message) {
		return message.replace(id(owner), "ID").replace(id(stranger), "ID");
	}

	private static String refusal(String id, Person account) {
		try {
			TidResolver.resolveFile(id, rights(account));
		} catch (IllegalArgumentException ex) {
			return ex.getMessage();
		}
		fail("Expected a refusal of " + id + ".");
		return null;
	}

	private static void assertRefused(Runnable resolution) {
		try {
			resolution.run();
		} catch (IllegalArgumentException ex) {
			return;
		}
		fail("Expected a refusal.");
	}

	/**
	 * The model, the services deciding the rights, the store of the conversations and TL-Script.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestObjectFiles.class),
				ModelService.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}

}
