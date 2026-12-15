/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.form.component.I18NConstants;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.StoreFormStateAction;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithTransactionAction;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.Resources;

/**
 * Tests the message of the revision a {@code <form>} stores its input in, see
 * {@link FormElement.Config#getCommitMessage()}.
 */
public class TestFormCommitMessage extends AbstractModelAccessTest {

	private static final String INPUT = "item";

	private static final String FORM = "form";

	private static final String STORE_FORM_STATE = "store-form-state";

	private static final String WITH_TRANSACTION = "with-transaction";

	private static final String OBJECT_FIELDS_MODULE = "TestViewObjectFields";

	/** The reference of a holder to its detail. */
	private static final String DETAIL = "detail";

	/** The message configured for the form in the tests. */
	private static final ResKey1 FORM_MESSAGE = I18NConstants.PERFORMED__OPERATION;

	/** The message configured for the transaction around the storing of the form. */
	private static final ResKey1 TRANSACTION_MESSAGE = I18NConstants.CREATED__MODEL;

	private static final String NO_LOCK = "<lockHandler class='" + NoTokenHandling.class.getName() + "'/>";

	private static final String CUSTOM_FORM = "<" + FORM + " input='" + INPUT + "' "
		+ WithCommitMessage.COMMIT_MESSAGE + "='" + FORM_MESSAGE.getKey() + "'>" + NO_LOCK + "</" + FORM + ">";

	private static final String DEFAULT_FORM = "<" + FORM + " input='" + INPUT + "'>" + NO_LOCK + "</" + FORM + ">";

	/** The label of the project before the change, which the message names. */
	private static final String ORIGINAL = "project";

	private static final String CHANGED = "changed";

	private DefaultViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	/** Saving the form uses the configured message, filled with the label of the object. */
	public void testSaveCustom() throws Exception {
		FormControl form = editedProject(CUSTOM_FORM);

		form.executeSave();

		assertStored(FORM_MESSAGE.fill(ORIGINAL));
	}

	/** Without a configured message, saving the form names the updated object. */
	public void testSaveDefault() throws Exception {
		FormControl form = editedProject(DEFAULT_FORM);

		form.executeSave();

		assertStored(I18NConstants.UPDATED__MODEL.fill(ORIGINAL));
	}

	/** An action storing the form outside of a transaction uses the message of the form. */
	public void testStoreFormState() throws Exception {
		FormControl form = editedProject(CUSTOM_FORM);

		store(form, "<" + STORE_FORM_STATE + "/>");

		assertStored(FORM_MESSAGE.fill(ORIGINAL));
	}

	/** Within a transaction, the message of the transaction is used, not the one of the form. */
	public void testStoreFormStateInTransaction() throws Exception {
		FormControl form = editedProject(CUSTOM_FORM);

		store(form, "<" + WITH_TRANSACTION + " " + WithCommitMessage.COMMIT_MESSAGE + "='"
			+ TRANSACTION_MESSAGE.getKey() + "'><" + STORE_FORM_STATE + "/></" + WITH_TRANSACTION + ">");

		assertStored(TRANSACTION_MESSAGE.fill(ORIGINAL));
	}

	/**
	 * A stored object edited along with a new one is committed on its own, with the message of the
	 * form naming that stored object.
	 */
	public void testStoreAlongNewObjectCustom() throws Exception {
		checkStoreAlong(CUSTOM_FORM, FORM_MESSAGE, true);
	}

	/** Without a configured message, the default message names the object stored along. */
	public void testStoreAlongNewObjectDefault() throws Exception {
		checkStoreAlong(DEFAULT_FORM, I18NConstants.UPDATED__MODEL, true);
	}

	/** An object stored along with a stored one is committed under the message naming the latter. */
	public void testStoreAlongStoredObject() throws Exception {
		checkStoreAlong(CUSTOM_FORM, FORM_MESSAGE, false);
	}

	/**
	 * The rows of a table in the form are committed with the form, under the message of the form,
	 * not the one of the table.
	 */
	public void testRowsStoredWithForm() throws Exception {
		FormControl form = form("<" + FORM + " input='" + INPUT + "' " + WithCommitMessage.COMMIT_MESSAGE + "='"
			+ FORM_MESSAGE.getKey() + "'>" + NO_LOCK
			+ "<table inputs='" + INPUT + "' rows='$" + INPUT + ".get(`" + qualified(PROJECT) + "#" + TASKS + "`)'"
			+ " types='" + qualified(TASK) + "' row-edit='ALL' " + WithCommitMessage.COMMIT_MESSAGE + "='"
			+ TRANSACTION_MESSAGE.getKey() + "'><columns><column attribute='" + NAME + "'/></columns></table>"
			+ "</" + FORM + ">", _project);
		RowSetTableControl table = (RowSetTableControl) form.displayedChildren().iterator().next();
		assertTrue(form.enterEditMode());
		table.session().findRow(_task).tUpdateByName(NAME, CHANGED);
		long before = lastRevision();

		form.executeSave();

		assertEquals(CHANGED, _task.tValueByName(NAME));
		assertEquals("The changes are stored in one revision.", before + 1, lastRevision());
		assertLastMessage(FORM_MESSAGE.fill(ORIGINAL));
	}

	private void checkStoreAlong(String formXml, ResKey1 message, boolean newHolder) throws Exception {
		TLObject detail = newObject(OBJECT_FIELDS_MODULE + ":Detail", "detail");
		TLObject holder = newObject(OBJECT_FIELDS_MODULE + ":Holder", "holder");
		if (newHolder) {
			holder = TransientObjectFactory.INSTANCE.createObject((TLClass) holder.tType());
			holder.tUpdateByName(DETAIL, detail);
		} else {
			try (Transaction tx = kb().beginTransaction()) {
				holder.tUpdateByName(DETAIL, detail);
				tx.commit();
			}
		}
		FormControl form = form(formXml, holder);
		ObjectFieldsControl nested = new ObjectFieldsControl(_context, form, DETAIL, false, null);
		assertTrue(form.enterEditMode());
		nested.getCurrentObject().tUpdateByName(NAME, CHANGED);
		long before = lastRevision();

		form.executeSave();

		assertEquals(CHANGED, detail.tValueByName(NAME));
		assertEquals("The changes are stored in one revision.", before + 1, lastRevision());
		assertLastMessage(message.fill(newHolder ? "detail" : "holder"));
	}

	private FormControl editedProject(String formXml) throws ConfigurationException {
		FormControl form = form(formXml, _project);
		assertTrue(form.enterEditMode());
		form.getOverlay().tUpdateByName(NAME, CHANGED);
		return form;
	}

	private FormControl form(String xml, TLObject object) throws ConfigurationException {
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		input.set(object);
		_context.registerChannel(INPUT, input);

		FormElement element = (FormElement) instantiate(read(xml, Map.of(FORM, FormElement.Config.class)));
		return (FormControl) element.createControl(_context);
	}

	private void store(FormControl form, String actionXml) throws ConfigurationException {
		_context.setFormModel(form);
		ViewAction action = (ViewAction) instantiate(read(actionXml, Map.of(
			STORE_FORM_STATE, StoreFormStateAction.Config.class,
			WITH_TRANSACTION, WithTransactionAction.Config.class)));
		action.execute(_context, _project);
	}

	private void assertStored(ResKey message) {
		assertEquals(CHANGED, _project.tValueByName(NAME));
		assertLastMessage(message);
	}

	private static void assertLastMessage(ResKey expected) {
		Resources resources = Resources.getInstance(Locale.ENGLISH);
		assertEquals(resources.getString(expected),
			resources.getString(kb().getHistoryManager().getRevision(lastRevision()).getLog()));
	}

	private static long lastRevision() {
		return kb().getHistoryManager().getLastRevision();
	}

	private static PolymorphicConfiguration<?> read(String xml, Map<String, Class<?>> rootTags)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFormCommitMessage.class);
		ConfigurationReader reader = new ConfigurationReader(context, rootTags.entrySet().stream()
			.collect(Collectors.toMap(Map.Entry::getKey,
				entry -> TypedConfiguration.getConfigurationDescriptor(entry.getValue()))));
		reader.setSource(CharacterContents.newContent(xml));
		PolymorphicConfiguration<?> result = (PolymorphicConfiguration<?>) reader.read();
		context.checkErrors();
		return result;
	}

	private static Object instantiate(PolymorphicConfiguration<?> config) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFormCommitMessage.class);
		Object result = context.getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the services building the fields and the columns of a table.
	 */
	public static Test suite() {
		return suiteWith(TestFormCommitMessage.class, TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, FieldControlService.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE);
	}

}
