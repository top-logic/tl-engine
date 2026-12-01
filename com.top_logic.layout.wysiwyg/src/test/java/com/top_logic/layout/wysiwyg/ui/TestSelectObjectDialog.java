/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.util.Arrays;
import java.util.List;

import javax.swing.DefaultListModel;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.html.SafeHTML;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.form.model.CommandField;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.model.ListField;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.form.template.FormGroupControl;
import com.top_logic.layout.structure.DefaultDialogModel;
import com.top_logic.layout.structure.DefaultLayoutData;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkService;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * Test for {@link SelectObjectDialog}.
 *
 * <p>
 * The dialog inserts a link to the chosen object into the text of the editor. It sends the markup
 * of the link, with the label of the object, to the browser as an argument of a JavaScript call.
 * The label is a value of the object: everybody who may name the object chooses it. The tests read
 * this call from the response as the browser reads it.
 * </p>
 */
public class TestSelectObjectDialog extends TestControl {

	/** The JavaScript function that inserts the link into the editor. */
	private static final String INSERT_LINK = "services.wysiwyg.StructuredText.insertLink";

	private MainLayout _mainLayout;

	private StructuredTextControl _control;

	private Group _linkedObject;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		StringField field = FormFactory.newStringField("text");
		FormContext form = new FormContext("form", ResPrefix.forTest("form"));
		form.addMember(field);
		_control = new StructuredTextControl(field);
		writeControl(_control);

		_mainLayout = ((ControlSupport) displayContext().getExecutionScope()).getComponent().getMainLayout();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_linkedObject != null) {
			try (Transaction tx = beginTransaction()) {
				_linkedObject.tDelete();
				tx.commit();
			}
			_linkedObject = null;
		}
		_mainLayout = null;
		_control = null;
		super.tearDown();
	}

	/**
	 * A label with a quote, a backslash and a line break stays inside the string of the link.
	 */
	public void testLabelStaysInsideTheString() throws Exception {
		assertInsertedLink("Team 'A' \\ 2\nnext");
	}

	/**
	 * A plain label gives the same values to the browser as without the quoting.
	 */
	public void testPlainLabel() throws Exception {
		assertInsertedLink("Team A");
	}

	private void assertInsertedLink(String label) throws Exception {
		_linkedObject = createObject(label);
		insertLinkTo(_linkedObject);

		List<String> calls = ClientScripts.calls(displayContext(), _mainLayout, INSERT_LINK);
		assertEquals("Number of inserted links: " + calls, 1, calls.size());
		String editorId = _control.getID();
		String link = TLObjectLinkUtil.getLink(_linkedObject, label, null);
		assertEquals(Arrays.asList(editorId, editorId + "-content", link),
			ClientScripts.stringArguments(calls.get(0), INSERT_LINK));
	}

	/**
	 * An object whose label is the given text.
	 */
	private static Group createObject(String label) {
		try (Transaction tx = beginTransaction()) {
			Group result = Group.createGroup(label);
			tx.commit();
			return result;
		}
	}

	private static Transaction beginTransaction() {
		return PersistencyLayer.getKnowledgeBase()
			.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	/**
	 * Chooses the given object in the dialog of the editor and accepts it, as the user does.
	 */
	private void insertLinkTo(Group object) {
		DefaultDialogModel dialog = new DefaultDialogModel(DefaultLayoutData.scrollingLayout(720, 470),
			Fragments.empty(), true, true, null);
		FormGroupControl dialogContent =
			(FormGroupControl) new SelectObjectDialog(_control).getFormGroupControl(dialog);
		FormGroup form = (FormGroup) dialogContent.getModel();

		ListField options = (ListField) form.getMember("tlObjectOptions");
		@SuppressWarnings("unchecked")
		DefaultListModel<Object> optionList = (DefaultListModel<Object>) options.getListModel();
		optionList.addElement(object);
		options.getSelectionModel().setSelectionInterval(0, 0);

		CommandField accept = (CommandField) ((FormGroup) form.getMember("buttons")).getMember("acceptCommand");
		accept.executeCommand(displayContext());
	}

	/**
	 * The suite starting the services that build the links to the objects.
	 */
	public static Test suite() {
		return suite(ServiceTestSetup.createSetup(TestSelectObjectDialog.class,
			StructuredTextConfigService.Module.INSTANCE,
			BookmarkService.Module.INSTANCE,
			SafeHTML.Module.INSTANCE));
	}

}
