/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import junit.framework.Test;

import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.RefreshTokenGrant;
import com.nimbusds.oauth2.sdk.TokenErrorResponse;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.token.Tokens;
import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.accesstoken.SecretTokens;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.diff.compare.CreateModelPatch;
import com.top_logic.element.model.diff.config.DiffElement;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.oauth.server.model.OAuthToken;
import com.top_logic.oauth.server.model.TlOauthServerFactory;

/**
 * Test of the migration script {@link #MIGRATION}, which gives the hashes the authorization server
 * stores the type {@link #SECRET_TYPE}.
 *
 * <p>
 * The test signs in a client, converts the stored model to the state before the migration (all
 * hashes of the type <code>tl.core:String</code>), runs the processors of the migration script,
 * and checks the stored model baseline against the configured model and that the refresh token
 * issued before is accepted and rotated. The tables of the authorization server are not touched by
 * either step.
 * </p>
 */
public class TestOAuthSecretMigration extends AbstractOAuthServerTest {

	private static final String MIGRATION_MODULE = "tl-oauth-server";

	private static final String MIGRATION = "Ticket_30696_oauth_secrets";

	private static final String SECRET_TYPE = "tl.core:Secret";

	private static final String STRING_TYPE = "tl.core:String";

	/** The attributes the migration changes. */
	private static final List<String> HASHES = List.of(
		"tl.oauth.server:OAuthGrant#codeHash",
		"tl.oauth.server:OAuthToken#tokenHash",
		"tl.oauth.server:OAuthToken#predecessorHash",
		"tl.oauth.server:OAuthAuthorizationCode#codeHash",
		"tl.oauth.server:OAuthPendingAuthorization#idHash");

	/**
	 * Converts the stored model to the one before the migration: all {@link #HASHES} of the type
	 * {@link #STRING_TYPE}.
	 */
	private static final String TO_OLD_STATE = """
		<migration config:interface="com.top_logic.knowledge.service.migration.MigrationConfig"
			xmlns:config="http://www.top-logic.com/ns/config/6.0"
		>
			<version name="TestOAuthSecretMigration_old_state" module="tl-oauth-server"/>
			<processors>
				<update-property name="tl.oauth.server:OAuthGrant#codeHash" new-type="tl.core:String"/>
				<update-property name="tl.oauth.server:OAuthToken#tokenHash" new-type="tl.core:String"/>
				<update-property name="tl.oauth.server:OAuthToken#predecessorHash" new-type="tl.core:String"/>
				<update-property name="tl.oauth.server:OAuthAuthorizationCode#codeHash" new-type="tl.core:String"/>
				<update-property name="tl.oauth.server:OAuthPendingAuthorization#idHash" new-type="tl.core:String"/>
			</processors>
		</migration>
		""";

	/**
	 * After the migration, the stored model of the hashes is the configured one, and a refresh
	 * token issued before is exchanged for a new pair once: the new refresh token names it as its
	 * predecessor, and presenting it again is refused.
	 */
	public void testRefreshTokenIssuedBeforeMigration() throws Exception {
		String clientId = register(REDIRECT_URI);
		Tokens before = signIn(clientId);

		run(oldState());
		for (String hash : HASHES) {
			assertEquals("Not in the old state.", STRING_TYPE, storedType(hash));
		}

		BufferingProtocol readLog = new BufferingProtocol();
		MigrationConfig migration =
			MigrationUtil.readMigration(readLog, MIGRATION_MODULE, MIGRATION + MigrationUtil.MIGRATION_FILE_SUFFIX);
		assertFalse("Migration script not readable: " + readLog.getErrors(), readLog.hasErrors());
		run(migration);

		for (String hash : HASHES) {
			assertEquals(SECRET_TYPE, storedType(hash));
		}
		assertNoHashChangeByModelUpgrade();

		TokenResponse refreshed = token(new RefreshTokenGrant(before.getRefreshToken()), clientId, null);
		assertTrue(String.valueOf(refreshed), refreshed.indicatesSuccess());
		Tokens after = refreshed.toSuccessResponse().getTokens();
		String oldRefresh = before.getRefreshToken().getValue();
		String newRefresh = after.getRefreshToken().getValue();
		assertFalse("The refresh token is rotated.", newRefresh.equals(oldRefresh));
		assertEquals(new Secret(SecretTokens.hash(oldRefresh)), storedToken(newRefresh).getPredecessorHash());

		TokenResponse reused = token(new RefreshTokenGrant(before.getRefreshToken()), clientId, null);
		assertFalse(String.valueOf(reused), reused.indicatesSuccess());
		assertEquals(OAuth2Error.INVALID_GRANT.getCode(),
			((TokenErrorResponse) reused).getErrorObject().getCode());
	}

	private static OAuthToken storedToken(String plain) {
		Iterator<KnowledgeItem> hits = PersistencyLayer.getKnowledgeBase().getObjectsByAttribute(
			TlOauthServerFactory.KO_NAME_O_AUTH_TOKEN, OAuthToken.TOKEN_HASH_ATTR, SecretTokens.hash(plain));
		assertTrue("No stored token.", hits.hasNext());
		return hits.next().getWrapper();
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
	 * The qualified name of the type of the given attribute in the stored model baseline.
	 */
	private static String storedType(String qualifiedPartName) throws Exception {
		return TLModelUtil.qualifiedName(TLModelUtil.<TLTypePart> findPart(storedModel(), qualifiedPartName).getType());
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
	 * model: it must find nothing to change for the {@link #HASHES}.
	 */
	private static void assertNoHashChangeByModelUpgrade() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		TLModel configured =
			DynamicModelService.loadTransientModel(log, DynamicModelService.getInstance().getModelConfig());
		assertFalse("Configured model not loadable: " + log.getErrors(), log.hasErrors());

		CreateModelPatch patchCreator = new CreateModelPatch();
		patchCreator.addPatch(storedModel(), configured);
		List<String> hashChanges = new ArrayList<>();
		for (DiffElement element : patchCreator.getPatch()) {
			String description = TypedConfiguration.toString(element);
			if (HASHES.stream().anyMatch(description::contains)) {
				hashChanges.add(description);
			}
		}
		assertEquals("The model upgrade changes a hash of the authorization server.", List.of(), hashChanges);
	}

	private static ConnectionPool pool() {
		return KBUtils.getConnectionPool(PersistencyLayer.getKnowledgeBase());
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return suite(TestOAuthSecretMigration.class);
	}

}
