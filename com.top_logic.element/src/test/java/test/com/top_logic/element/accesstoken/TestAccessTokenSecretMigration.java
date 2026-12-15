/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.accesstoken;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.diff.compare.CreateModelPatch;
import com.top_logic.element.model.diff.config.DiffElement;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLFullTextRelevant;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the migration script {@link #MIGRATION}, which gives the hash and the session key of an
 * access token the type {@link #SECRET_TYPE}.
 *
 * <p>
 * The test creates a token, converts the stored model to the state before the migration (both
 * attributes of the type <code>tl.core:String</code>, not relevant for the full text), runs the
 * processors of the migration script, and checks the stored model baseline against the configured
 * model and that the token is still found by what its owner presents. The table of the tokens is
 * not touched by either step.
 * </p>
 */
public class TestAccessTokenSecretMigration extends BasicTestCase {

	private static final String MIGRATION_MODULE = "tl-element";

	private static final String MIGRATION = "Ticket_30696_access_token_secrets";

	private static final String SECRET_TYPE = "tl.core:Secret";

	private static final String STRING_TYPE = "tl.core:String";

	/** A permission of the test configuration that binds to the session. */
	private static final String ACT = "test-act";

	private static final String SESSION = "session-before-migration";

	/**
	 * Converts the stored model to the one before the migration: the hash and the session key of
	 * the type {@link #STRING_TYPE}, annotated as not relevant for the full text.
	 */
	private static final String TO_OLD_STATE = """
		<migration config:interface="com.top_logic.knowledge.service.migration.MigrationConfig"
			xmlns:config="http://www.top-logic.com/ns/config/6.0"
		>
			<version name="TestAccessTokenSecretMigration_old_state" module="tl-element"/>
			<processors>
				<update-property name="tl.accounts:AccessToken#secretHash" new-type="tl.core:String"/>
				<add-annotations name="tl.accounts:AccessToken#secretHash">
					<annotations>
						<fulltext-relevant value="false"/>
					</annotations>
				</add-annotations>
				<update-property name="tl.accounts:AccessToken#sessionKey" new-type="tl.core:String"/>
				<add-annotations name="tl.accounts:AccessToken#sessionKey">
					<annotations>
						<fulltext-relevant value="false"/>
					</annotations>
				</add-annotations>
			</processors>
		</migration>
		""";

	/**
	 * After the migration, the stored model of the token type is the configured one, and a token
	 * created before is still found by its plain text, with its hash and session key as
	 * {@link Secret}s.
	 */
	public void testMigration() throws Exception {
		AccessTokens.Created created = AccessTokens.create(PersonManager.getManager().getRoot(), "before migration",
			null, List.of(ACT), SESSION);
		try {
			run(oldState());
			assertEquals("Not in the old state.", STRING_TYPE, storedType(AccessToken.SECRET_HASH_ATTR));
			assertEquals("Not in the old state.", STRING_TYPE, storedType(AccessToken.SESSION_KEY_ATTR));

			BufferingProtocol readLog = new BufferingProtocol();
			MigrationConfig migration =
				MigrationUtil.readMigration(readLog, MIGRATION_MODULE, MIGRATION + MigrationUtil.MIGRATION_FILE_SUFFIX);
			assertFalse("Migration script not readable: " + readLog.getErrors(), readLog.hasErrors());
			run(migration);

			for (String attribute : List.of(AccessToken.SECRET_HASH_ATTR, AccessToken.SESSION_KEY_ATTR)) {
				assertEquals(SECRET_TYPE, storedType(attribute));
				assertNull("The full text annotation is removed from " + attribute + ".",
					storedPart(attribute).getAnnotation(TLFullTextRelevant.class));
			}
			assertNoTokenChangeByModelUpgrade();

			AccessToken found = AccessTokens.find(created.plain());
			assertEquals("The token is found by its plain text.", created.token(), found);
			assertEquals(new Secret(AccessTokens.hash(created.plain())), found.getSecretHash());
			assertEquals(new Secret(SESSION), found.getSessionKey());
		} finally {
			AccessTokens.revoke(created.token());
		}
	}

	private static MigrationConfig oldState() throws Exception {
		return (MigrationConfig) TypedConfiguration.parse(CharacterContents.newContent(TO_OLD_STATE));
	}

	/**
	 * Runs the processors of the given migration as the migration does, and stores the resulting
	 * schema.
	 */
	private static void run(MigrationConfig migration) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection);
			for (PolymorphicConfiguration<? extends MigrationProcessor> processorConfig : migration.getProcessors()) {
				MigrationProcessor processor =
					SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(processorConfig);
				processor.doMigration(context, log, connection);
			}
			KBSchemaUtil.storeSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME,
				context.getPersistentSchema());
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertFalse(migration.getVersion() + " reported errors: " + log.getErrors(), log.hasErrors());
	}

	/**
	 * The qualified name of the type of the given token attribute in the stored model baseline.
	 */
	private static String storedType(String attribute) throws Exception {
		return TLModelUtil.qualifiedName(storedPart(attribute).getType());
	}

	/**
	 * The given token attribute in the stored model baseline.
	 */
	private static TLStructuredTypePart storedPart(String attribute) throws Exception {
		TLClass type = (TLClass) TLModelUtil.findType(storedModel(),
			TLModelUtil.qualifiedName(AccessToken.MODULE, AccessToken.ACCESS_TOKEN_TYPE));
		return type.getPartOrFail(attribute);
	}

	private static TLModel storedModel() throws Exception {
		String baseline;
		PooledConnection connection = pool().borrowReadConnection();
		try {
			baseline = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY,
				DynamicModelService.APPLICATION_MODEL_PROPERTY);
		} finally {
			pool().releaseReadConnection(connection);
		}
		assertNotNull("No model baseline stored.", baseline);

		BufferingProtocol log = new BufferingProtocol();
		TLModel stored = DynamicModelService.loadTransientModel(log, baseline);
		assertFalse("Stored model not loadable: " + log.getErrors(), log.hasErrors());
		return stored;
	}

	/**
	 * The automatic model upgrade on startup compares the stored baseline with the configured
	 * model: it must find nothing to change for the hash or the session key of a token.
	 */
	private static void assertNoTokenChangeByModelUpgrade() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		TLModel configured =
			DynamicModelService.loadTransientModel(log, DynamicModelService.getInstance().getModelConfig());
		assertFalse("Configured model not loadable: " + log.getErrors(), log.hasErrors());

		CreateModelPatch patchCreator = new CreateModelPatch();
		patchCreator.addPatch(storedModel(), configured);
		List<String> tokenChanges = new ArrayList<>();
		for (DiffElement element : patchCreator.getPatch()) {
			String description = TypedConfiguration.toString(element);
			if (description.contains(AccessToken.SECRET_HASH_ATTR) || description.contains(AccessToken.SESSION_KEY_ATTR)) {
				tokenChanges.add(description);
			}
		}
		assertEquals("The model upgrade changes the hash or the session key of a token.", List.of(), tokenChanges);
	}

	private static ConnectionPool pool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestAccessTokenSecretMigration.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE,
			AccessTokenPermissions.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
