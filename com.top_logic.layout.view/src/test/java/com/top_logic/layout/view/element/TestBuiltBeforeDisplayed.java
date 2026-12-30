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
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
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
 * Tests that content built while its container is not displayed shows the objects as they are when
 * it is displayed for the first time.
 *
 * <p>
 * A <code>&lt;switch&gt;</code> follows its input also in a tab the user has left, so it builds the
 * content of a case there. The content begins to follow its objects only when the user returns to
 * the tab, and an object may be edited until then.
 * </p>
 */
public class TestBuiltBeforeDisplayed extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewComputedField";

	private static final String PART_TYPE = MODULE_NAME + ":Part";

	private static final String ORDER_TYPE = MODULE_NAME + ":Order";

	private static final String MAIN_PART = "mainPart";

	private static final String SELECTED = "selected";

	private static final String FIRST_TAB = "first";

	private static final String SECOND_TAB = "second";

	private static final String OLD_NAME = "Bolt";

	private static final String NEW_NAME = "Screw";

	private static final String ROW_COMMAND = "Dispatch";

	/** A tab bar whose second tab shows the given content for the selected object. */
	private static final String VIEW = """
		<view>
			<tab-bar active-tab="second">
				<tab id="first"/>
				<tab id="second">
					<switch input="selected">
						<case test="$selected != null">
							%s
						</case>
					</switch>
				</tab>
			</tab-bar>
		</view>
		""";

	private GlobalModelEventForwarder _scope;

	private DefaultViewChannel _selected;

	private ReactTabBarControl _tabs;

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
		if (_tabs != null) {
			_tabs.detach();
			_tabs.cleanupTree();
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
		show(VIEW.formatted("<value-input value=\"selected\" type=\"PART\"/>".replace("PART", PART_TYPE)));
		_selected.set(_part);
		assertDisplayed(OLD_NAME, NEW_NAME);

		_tabs.selectTab(FIRST_TAB);
		commit(_part, NAME, NEW_NAME);
		_scope.synthesizeModelEvents();

		_tabs.selectTab(SECOND_TAB);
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
		show(VIEW.formatted("""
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
			""".replace("PART", PART_TYPE).replace("ORDER", ORDER_TYPE).replace("COMMAND", ROW_COMMAND)));
		_tabs.selectTab(FIRST_TAB);

		_selected.set(_part);
		commit(_order, NAME, "released");
		_scope.synthesizeModelEvents();

		_tabs.selectTab(SECOND_TAB);
		assertDisplayed(ROW_COMMAND, NEW_NAME);
	}

	/** Displays the given content first after the name of the {@link #_part} was edited. */
	private void assertShowsEdit(TLObject selected, String content) throws Exception {
		show(VIEW.formatted(content.replace("PART", PART_TYPE).replace("ORDER", ORDER_TYPE)));
		_tabs.selectTab(FIRST_TAB);

		_selected.set(selected);
		commit(_part, NAME, NEW_NAME);
		_scope.synthesizeModelEvents();

		_tabs.selectTab(SECOND_TAB);
		assertDisplayed(NEW_NAME, OLD_NAME);
	}

	private void assertDisplayed(String expected, String unexpected) {
		String state = _tabs.stateAsJSON();
		assertTrue(state, state.contains(expected));
		assertFalse(state, state.contains(unexpected));
	}

	private void commit(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private void show(String view) throws Exception {
		ViewContext context = new DefaultViewContext(new CommittedModelChanges.ScopedReactContext(_scope));
		_selected = new DefaultViewChannel(SELECTED);
		context.registerChannel(SELECTED, _selected);

		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, "built-before-displayed.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestBuiltBeforeDisplayed.class);
		UIElement element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		ReactControl control = (ReactControl) element.createControl(context);
		_tabs = (ReactTabBarControl) control;
		_tabs.attach();
		_tabs.stateAsJSON();
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestBuiltBeforeDisplayed.class, TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE,
			ResourcesModule.Module.INSTANCE, LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE,
			ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE);
	}

}
