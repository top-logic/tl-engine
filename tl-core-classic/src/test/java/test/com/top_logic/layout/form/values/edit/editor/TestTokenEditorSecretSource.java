/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.form.values.edit.editor;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.credential.MemorySecretStore;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.EnvironmentSecretStore;
import com.top_logic.basic.credential.I18NConstants;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStore;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.CommandField;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.form.values.edit.editor.TokenEditor;
import com.top_logic.layout.form.values.edit.editor.TokenEditor.DisplayTokenDialog;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;
import com.top_logic.layout.form.values.edit.initializer.InitializerUtil;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Test case for a {@link TokenEditor} on a property holding a {@link SecretSource}: the generated
 * token is written to the writable store of the {@link SecretStoreService}, the configuration
 * holds only the name of the secret.
 */
@SuppressWarnings("javadoc")
public class TestTokenEditorSecretSource extends TestCase {

	private static final String TOKEN_NAME = "test_token_editor_token";

	public interface SecretProperties extends ConfigurationItem {

		String TOKEN = "token";

		@Name(TOKEN)
		@Mandatory
		@Format(SecretSourceFormat.class)
		@PropertyEditor(TokenEditor.class)
		PolymorphicConfiguration<? extends SecretSource> getToken();

		void setToken(PolymorphicConfiguration<? extends SecretSource> value);

	}

	public interface OptionalSecretProperties extends ConfigurationItem {

		String TOKEN = "token";

		@Name(TOKEN)
		@Format(SecretSourceFormat.class)
		@PropertyEditor(TokenEditor.class)
		PolymorphicConfiguration<? extends SecretSource> getToken();

		void setToken(PolymorphicConfiguration<? extends SecretSource> value);

	}

	public interface PlainSecretProperties extends ConfigurationItem {

		String SECRET = "secret";

		@Name(SECRET)
		@Mandatory
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getSecret();

	}

	private PolymorphicConfiguration<? extends SecretStore> _savedStore;

	private Map<String, SecretStoreService.SecretOverride> _savedOverrides;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SecretStoreService.Config global = global();
		_savedStore = global.getStore();
		_savedOverrides = new LinkedHashMap<>(global.getOverrides());
		global.getOverrides().clear();
		installStore(TypedConfiguration.newConfigItem(MemorySecretStore.Config.class));
	}

	@Override
	protected void tearDown() throws Exception {
		SecretStoreService.Config global = global();
		global.setStore(_savedStore);
		global.getOverrides().clear();
		global.getOverrides().putAll(_savedOverrides);
		restartService();
		super.tearDown();
	}

	public void testPlainSecretPreselectsNamed() {
		PlainSecretProperties model = TypedConfiguration.newConfigItem(PlainSecretProperties.class);
		FormGroup group = build(model);

		assertTrue("The named source is preselected: " + model.getSecret(),
			model.getSecret() instanceof NamedSecretSource.Config);
		assertNotNull("The name of the secret is edited.", findMember(group, NamedSecretSource.Config.NAME));
		assertNull("No token generation without token editor.", findMember(group, TokenEditor.GENERATE_COMMAND));
	}

	public void testNamedPreselectedWithGenerateCommand() {
		SecretProperties model = TypedConfiguration.newConfigItem(SecretProperties.class);
		FormGroup group = build(model);

		assertTrue("The named source is preselected: " + model.getToken(),
			model.getToken() instanceof NamedSecretSource.Config);
		CommandField generate = generateCommand(group);
		assertNotNull("The token can be generated for a named secret.", generate);
		assertEquals("No token can be generated without name.",
			com.top_logic.layout.form.values.edit.editor.I18NConstants.TOKEN_NAME_MISSING,
			generate.getNotExecutableReasonKey());
	}

	public void testGenerateStoresSecretUnderName() {
		SecretProperties model = TypedConfiguration.newConfigItem(SecretProperties.class);
		FormGroup group = build(model);
		nameField(group).setValue(TOKEN_NAME);

		assertTrue("Token can be generated: " + generateCommand(group).getNotExecutableReasonKey(),
			generateCommand(group).isExecutable());

		DisplayTokenDialog dialog = TokenEditor.createStoreDialog(TOKEN_NAME);
		String token = (String) dialog.getFormContext().getField(DisplayTokenDialog.TOKEN_FIELD).getValue();
		assertFalse("A token is generated.", token == null || token.isEmpty());

		HandlerResult result = dialog.getApplyClosure().executeCommand(DummyDisplayContext.newInstance());
		assertTrue("Storing the token failed: " + result, result.isSuccess());

		assertEquals("The token is stored under the configured name.", token,
			SecretStoreService.lookupSecret(TOKEN_NAME, SecretPhase.RUNTIME));
		NamedSecretSource.Config source = (NamedSecretSource.Config) model.getToken();
		assertEquals("The configuration holds the name.", TOKEN_NAME, source.getName());
		String xml = source.toString();
		assertFalse("The token is part of the configuration: " + xml, xml.contains(token));
	}

	public void testNoWritableStore() throws Exception {
		installStore(TypedConfiguration.newConfigItem(EnvironmentSecretStore.Config.class));

		SecretProperties model = TypedConfiguration.newConfigItem(SecretProperties.class);
		FormGroup group = build(model);
		nameField(group).setValue(TOKEN_NAME);

		CommandField generate = generateCommand(group);
		assertFalse("Generated without writable store.", generate.isExecutable());
		assertEquals(I18NConstants.ERROR_NO_WRITABLE_SECRET_STORE__NAME.fill(TOKEN_NAME),
			generate.getNotExecutableReasonKey());
	}

	public void testOverriddenName() throws Exception {
		EnvironmentSecretSource.Config overrideSource =
			TypedConfiguration.newConfigItem(EnvironmentSecretSource.Config.class);
		overrideSource.setName(TOKEN_NAME);
		SecretStoreService.SecretOverride override =
			TypedConfiguration.newConfigItem(SecretStoreService.SecretOverride.class);
		override.setName(TOKEN_NAME);
		override.setSource(overrideSource);
		global().getOverrides().put(TOKEN_NAME, override);
		restartService();

		SecretProperties model = TypedConfiguration.newConfigItem(SecretProperties.class);
		FormGroup group = build(model);
		nameField(group).setValue(TOKEN_NAME);

		CommandField generate = generateCommand(group);
		assertFalse("Generated for an overridden name.", generate.isExecutable());
		assertEquals(I18NConstants.ERROR_SECRET_OVERRIDDEN__NAME.fill(TOKEN_NAME),
			generate.getNotExecutableReasonKey());
	}

	public void testOptionalStartsWithoutSource() {
		OptionalSecretProperties model = TypedConfiguration.newConfigItem(OptionalSecretProperties.class);
		FormGroup group = build(model);

		assertNull("No source is preselected for an optional property.", model.getToken());
		assertNull(findMember(group, TokenEditor.GENERATE_COMMAND));

		model.setToken(TypedConfiguration.newConfigItem(NamedSecretSource.Config.class));
		assertNotNull("The token can be generated for a named secret.", generateCommand(group));
	}

	public void testConfiguredSourceKept() {
		SecretProperties model = TypedConfiguration.newConfigItem(SecretProperties.class);
		EnvironmentSecretSource.Config environment =
			TypedConfiguration.newConfigItem(EnvironmentSecretSource.Config.class);
		model.setToken(environment);
		FormGroup group = build(model);

		assertSame("A configured source is not replaced.", environment, model.getToken());
		assertNull("No token generation for an environment variable.",
			findMember(group, TokenEditor.GENERATE_COMMAND));
		assertNotNull("The name of the variable is edited.", findMember(group, EnvironmentSecretSource.Config.NAME));
	}

	private static CommandField generateCommand(FormGroup group) {
		return (CommandField) findMember(group, TokenEditor.GENERATE_COMMAND);
	}

	private static FormField nameField(FormGroup group) {
		FormContainer nameGroup = (FormContainer) findMember(group, NamedSecretSource.Config.NAME);
		return (FormField) nameGroup.getMember(NamedSecretSource.Config.NAME);
	}

	private static void installStore(PolymorphicConfiguration<? extends SecretStore> store) {
		global().setStore(store);
		restartService();
	}

	private static void restartService() {
		try {
			ModuleUtil.INSTANCE.restart(SecretStoreService.Module.INSTANCE);
		} catch (RestartException ex) {
			throw new AssertionError("Restart of the secret store service failed.", ex);
		}
	}

	private static SecretStoreService.Config global() {
		try {
			return (SecretStoreService.Config) ApplicationConfig.getInstance()
				.getServiceConfiguration(SecretStoreService.class);
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static FormGroup build(ConfigurationItem model) {
		FormGroup group = new FormGroup("group", null);
		EditorFactory editorFactory = new EditorFactory(
			ApplicationConfig.getInstance().getConfig(EditorFactory.Config.class), new InitializerIndex());
		InitializerUtil.initAll(editorFactory.getInitializer(), model);
		editorFactory.initEditorGroup(group, model);
		return group;
	}

	private static FormMember findMember(FormMember member, String name) {
		if (name.equals(member.getName())) {
			return member;
		}
		if (member instanceof FormContainer container) {
			for (Iterator<? extends FormMember> it = container.getMembers(); it.hasNext();) {
				FormMember result = findMember(it.next(), name);
				if (result != null) {
					return result;
				}
			}
		}
		return null;
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTokenEditorSecretSource.class, SecretStoreService.Module.INSTANCE));
	}

}
