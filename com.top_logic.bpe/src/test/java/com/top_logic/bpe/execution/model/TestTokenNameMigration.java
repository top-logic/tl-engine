/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.model;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.db.sql.CompiledStatement;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.diff.compare.CreateModelPatch;
import com.top_logic.element.model.diff.config.DiffElement;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.internal.PersistentModelPart;
import com.top_logic.model.migration.Util;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the migration script {@link #MIGRATION}, which replaces the computation of
 * {@link Token#getName()}.
 *
 * <p>
 * The test gives the attribute another computation in the stored model, runs the processors of the
 * migration script, and checks that the stored model has the annotations of the configured model
 * again, in both places the model is stored: the model baseline and the model elements.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestTokenNameMigration extends BasicTestCase {

	private static final String MIGRATION_MODULE = "tl-bpe";

	private static final String MIGRATION = "Ticket_30834_task_name_fallback";

	private static final String TOKEN_NAME = "tl.bpe.execution:Token#name";

	/** Converts the stored model to one with another computation of the attribute. */
	private static final String TO_OLD_STATE = """
		<migration config:interface="com.top_logic.knowledge.service.migration.MigrationConfig"
			xmlns:config="http://www.top-logic.com/ns/config/6.0"
		>
			<version name="TestTokenNameMigration_old_state" module="tl-bpe"/>
			<processors>
				<add-annotations name="tl.bpe.execution:Token#name">
					<annotations>
						<storage-algorithm>
							<query>
								<expr>token -> 'old'</expr>
							</query>
						</storage-algorithm>
					</annotations>
				</add-annotations>
			</processors>
		</migration>
		""";

	public void testMigration() throws Exception {
		Set<String> configured = annotations(configuredModel());
		Set<String> elements = storedElementAnnotations();

		run((MigrationConfig) TypedConfiguration.parse(CharacterContents.newContent(TO_OLD_STATE)));
		assertFalse("Not in the old state.", configured.equals(annotations(storedModel())));
		assertFalse("Not in the old state.", elements.equals(storedElementAnnotations()));
		assertFalse("The model upgrade sees no difference.", changesByModelUpgrade().isEmpty());

		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration =
			MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION + MigrationUtil.MIGRATION_FILE_SUFFIX);
		assertFalse("Migration script not readable: " + log.getErrors(), log.hasErrors());
		run(migration);

		assertEquals(configured, annotations(storedModel()));
		assertEquals(elements, storedElementAnnotations());
		assertEquals("The model upgrade changes the attribute.", List.of(), changesByModelUpgrade());
	}

	/**
	 * A database in the state the migration depends on runs this migration next.
	 */
	public void testScheduled() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration =
			MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION + MigrationUtil.MIGRATION_FILE_SUFFIX);

		List<String> modules = MigrationUtil.getMigrationModules();
		Map<String, Version> stored = new HashMap<>(migration.getDependencies());
		stored.keySet().retainAll(modules);

		List<String> pending = new ArrayList<>();
		for (MigrationConfig config : MigrationUtil.relevantMigrations(log, modules, false, stored).getMigrations()) {
			if (MIGRATION_MODULE.equals(config.getVersion().getModule())) {
				pending.add(config.getVersion().getName());
			}
		}
		log.checkErrors();
		assertFalse("No migration scheduled.", pending.isEmpty());
		assertEquals(MIGRATION, pending.get(0));
	}

	/**
	 * Runs the processors of the given migration as the migration does.
	 */
	private static void run(MigrationConfig migration) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection);
			for (PolymorphicConfiguration<? extends MigrationProcessor> config : migration.getProcessors()) {
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config)
					.doMigration(context, log, connection);
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertFalse(migration.getVersion() + " reported errors: " + log.getErrors(), log.hasErrors());
	}

	/**
	 * The changes of the attribute the automatic model upgrade on startup finds when it compares the
	 * stored baseline with the configured model.
	 */
	private static List<String> changesByModelUpgrade() throws Exception {
		CreateModelPatch patchCreator = new CreateModelPatch();
		patchCreator.addPatch(storedModel(), configuredModel());
		List<String> result = new ArrayList<>();
		for (DiffElement element : patchCreator.getPatch()) {
			String description = TypedConfiguration.toString(element);
			if (description.contains(TOKEN_NAME)) {
				result.add(description);
			}
		}
		return result;
	}

	/**
	 * The serialized annotations of the attribute in the given model.
	 */
	private static Set<String> annotations(TLModel model) {
		TLClass type = (TLClass) TLModelUtil.findType(model,
			TLModelUtil.qualifiedName(TlBpeExecutionFactory.TL_BPE_EXECUTION_MODULE, Token.TOKEN_TYPE));
		return serialize(type.getPartOrFail(Token.NAME_ATTR).getAnnotations());
	}

	/**
	 * The serialized annotations stored in the database row of the attribute.
	 */
	private static Set<String> storedElementAnnotations() throws Exception {
		TLStructuredTypePart part = TlBpeExecutionFactory.getNameTokenAttr();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			CompiledStatement query = query(
				parameters(
					parameterDef(DBType.ID, "id"),
					parameterDef(DBType.LONG, "revMax")),
				select(
					columns(columnDef(SQLH.mangleDBName(PersistentModelPart.ANNOTATIONS_MO_ATTRIBUTE))),
					table(SQLH.mangleDBName(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE)),
					and(
						eqSQL(column(BasicTypes.IDENTIFIER_DB_NAME), parameter(DBType.ID, "id")),
						eqSQL(column(BasicTypes.REV_MAX_DB_NAME), parameter(DBType.LONG, "revMax")))))
							.toSql(connection.getSQLDialect());
			try (ResultSet result = query.executeQuery(connection, part.tIdLocal(), Revision.CURRENT_REV)) {
				assertTrue("Attribute not stored.", result.next());
				return serialize(Util.parsePersistentAnnotations(result.getString(1)).getAnnotations());
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	/**
	 * The annotations without their order, which has no meaning.
	 */
	private static Set<String> serialize(Collection<? extends TLAnnotation> annotations) {
		return annotations.stream().map(TypedConfiguration::toString).collect(Collectors.toSet());
	}

	private static TLModel configuredModel() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		TLModel result = DynamicModelService.loadTransientModel(log, DynamicModelService.getInstance().getModelConfig());
		assertFalse("Configured model not loadable: " + log.getErrors(), log.hasErrors());
		return result;
	}

	private static TLModel storedModel() throws Exception {
		PooledConnection connection = pool().borrowReadConnection();
		String baseline;
		try {
			baseline = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY,
				DynamicModelService.APPLICATION_MODEL_PROPERTY);
		} finally {
			pool().releaseReadConnection(connection);
		}
		assertNotNull("No model baseline stored.", baseline);

		BufferingProtocol log = new BufferingProtocol();
		TLModel result = DynamicModelService.loadTransientModel(log, baseline);
		assertFalse("Stored model not loadable: " + log.getErrors(), log.hasErrors());
		return result;
	}

	private static ConnectionPool pool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestTokenNameMigration.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
