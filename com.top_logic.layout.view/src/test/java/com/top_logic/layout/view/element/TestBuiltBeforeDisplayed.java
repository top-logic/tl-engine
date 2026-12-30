/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests that content built before it is displayed shows the objects as they are when it is displayed
 * for the first time.
 *
 * <p>
 * The controls of a page can be created long before the page is displayed. They begin to follow their
 * objects only when they are {@link ReactControl#attach() attached}, and an object may be edited until
 * then. The tests create the control of an element with its object selected already, edit the object,
 * and attach the control afterwards.
 * </p>
 */
public class TestBuiltBeforeDisplayed extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewComputedField";

	private static final String PART_TYPE = MODULE_NAME + ":Part";

	private static final String ORDER_TYPE = MODULE_NAME + ":Order";

	private static final String MAIN_PART = "mainPart";

	private static final String SELECTED = "selected";

	private static final String OLD_NAME = "Bolt";

	private static final String NEW_NAME = "Screw";

	private static final String ROW_COMMAND = "Dispatch";

	/** A view with the given content. */
	private static final String VIEW = "<view>%s</view>";

	private GlobalModelEventForwarder _scope;

	private ReactControl _control;

	private TLObject _part;

	private TLObject _order;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_part = newObject(PART_TYPE, OLD_NAME);
		_order = newObject(ORDER_TYPE, "order");
		commit(_order, MAIN_PART, _part);
		_scope = CommittedModelChanges.modelScope();
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_control != null) {
			_control.detach();
			_control.cleanupTree();
		}
		super.tearDown();
	}

	/** The rows of a table are the same, a cell shows an attribute. */
	public void testTable() throws Exception {
		assertShowsEdit(_part, """
			<table types="PART">
				<inputs><input channel="selected"/></inputs>
				<rows>[$selected]</rows>
				<columns><column attribute="name"/></columns>
			</table>
			""");
	}

	/** The entries of a list are the same, a line shows an attribute. */
	public void testDataList() throws Exception {
		assertShowsEdit(_part, """
			<data-list>
				<inputs><input channel="selected"/></inputs>
				<rows><![CDATA[selected -> list($selected)]]></rows>
				<lines><line attribute="name"/></lines>
			</data-list>
			""");
	}

	/** The nodes of a tree are the same, they show the label of their object. */
	public void testTree() throws Exception {
		assertShowsEdit(_order, """
			<tree>
				<inputs><input channel="selected"/></inputs>
				<root>$selected</root>
				<children><![CDATA[$node.instanceOf(`ORDER`) ? list($node.get(`ORDER#mainPart`)) : list()]]></children>
			</tree>
			""");
	}

	/** A text shows the label of the object on its channel. */
	public void testText() throws Exception {
		assertShowsEdit(_part, "<text input=\"selected\"/>");
	}

	/** A field of a form shows an attribute of the object. */
	public void testFormField() throws Exception {
		assertShowsEdit(_part, "<form input=\"selected\"><field attribute=\"name\"/></form>");
	}

	/** A field of a form shows the label of an object the attribute points to. */
	public void testFormReference() throws Exception {
		assertShowsEdit(_order, "<form input=\"selected\"><field attribute=\"mainPart\"/></form>");
	}

	/** An input shows the label of the selected option. */
	public void testValueInput() throws Exception {
		assertShowsEdit(_part, "<value-input value=\"selected\" type=\"PART\"/>");
	}

	/** An input displayed again shows the label its option has now. */
	public void testValueInputDisplayedAgain() throws Exception {
		build(_part, "<value-input value=\"selected\" type=\"PART\"/>");
		_control.attach();
		assertDisplayed(OLD_NAME, NEW_NAME);

		_control.detach();
		commit(_part, NAME, NEW_NAME);
		_scope.synthesizeModelEvents();

		_control.attach();
		assertDisplayed(NEW_NAME, OLD_NAME);
	}

	/** The fields of a computed object within a form show an attribute of that object. */
	public void testComputedObjectFields() throws Exception {
		assertShowsEdit(_order, """
			<form input="selected">
				<object-fields object="$selected.get(`ORDER#mainPart`)">
					<inputs><input channel="selected"/></inputs>
					<field attribute="name"/>
				</object-fields>
			</form>
			""");
	}

	/**
	 * A command of a row is offered by a rule reading another object than the row, which the table
	 * does not observe.
	 */
	public void testRowCommand() throws Exception {
		build(_part, """
			<table types="PART" activate-as="part">
				<inputs><input channel="selected"/></inputs>
				<rows>[$selected]</rows>
				<columns><column attribute="name"/></columns>
				<row-commands>
					<command class="com.top_logic.layout.view.command.GenericViewCommand">
						<label><en>COMMAND</en></label>
						<executability>
							<visible-if expr="$part.referers(`ORDER#mainPart`).filter(o -&gt; $o.get(`ORDER#name`) == 'released').size() &gt; 0"/>
						</executability>
					</command>
				</row-commands>
			</table>
			""".replace("COMMAND", ROW_COMMAND));
		commit(_order, NAME, "released");
		_scope.synthesizeModelEvents();

		_control.attach();
		assertDisplayed(ROW_COMMAND, NEW_NAME);
	}

	/** Displays the given content first after the name of the {@link #_part} was edited. */
	private void assertShowsEdit(TLObject selected, String content) throws Exception {
		build(selected, content);
		commit(_part, NAME, NEW_NAME);
		_scope.synthesizeModelEvents();

		_control.attach();
		assertDisplayed(NEW_NAME, OLD_NAME);
	}

	private void assertDisplayed(String expected, String unexpected) {
		String state = _control.stateAsJSON();
		assertTrue(state, state.contains(expected));
		assertFalse(state, state.contains(unexpected));
	}

	private void commit(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	/** Creates the {@link #_control} of the given content for the selected object, without displaying it. */
	private void build(TLObject selected, String content) throws Exception {
		ViewContext context = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(_scope));
		DefaultViewChannel channel = new DefaultViewChannel(SELECTED);
		channel.set(selected);
		context.registerChannel(SELECTED, channel);

		String view = VIEW.formatted(content.replace("PART", PART_TYPE).replace("ORDER", ORDER_TYPE));
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, "built-before-displayed.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestBuiltBeforeDisplayed.class);
		UIElement element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		_control = (ReactControl) element.createControl(context);
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestBuiltBeforeDisplayed.class, TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE);
	}

}
