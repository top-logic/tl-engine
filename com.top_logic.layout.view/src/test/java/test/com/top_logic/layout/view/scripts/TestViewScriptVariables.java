/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.scripts;

import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.layout.view.command.ExecutabilityConfig;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.model.search.script.ImplicitVariables;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.I18NConstants;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.util.Resources;

/**
 * Tests that instantiating a view rejects a script using a variable it does not see, see
 * {@link ImplicitVariables#checkVariables}.
 *
 * <p>
 * The services are those of {@link test.com.top_logic.layout.view.TestLoadViews}: the scripts are
 * not compiled against the application model, so the check must work on the parsed scripts.
 * </p>
 */
public class TestViewScriptVariables extends TestCase {

	private static final String UNDEFINED_VIEW = "undefined-variable.view.xml";

	private static final String DECLARED_VIEW = "declared-variable.view.xml";

	/**
	 * A computed column using a variable it does not declare fails the view with a message naming
	 * the view and the line of the column, the script property, the column, the variable, and how
	 * to declare the missing value.
	 */
	public void testUndefinedVariable() throws Exception {
		String error = instantiationError(UNDEFINED_VIEW);
		assertNotNull("An undefined variable must be rejected.", error);
		assertTrue(error, error.contains(UNDEFINED_VIEW + " line 8"));
		assertTrue(error, error.contains("\"" + ComputedColumn.Config.VALUE + "\" of \"undefinedColumn\""));
		assertTrue(error, error.contains("$undefined"));
		assertTrue(error, error.contains(Resources.getInstance().getString(I18NConstants.HINT_DECLARE_INPUT)));
	}

	/**
	 * The same variable declared as input of the column, a variable bound by a function in the
	 * script, and the row the column supplies are no errors.
	 */
	public void testDefinedVariables() throws Exception {
		assertNull(instantiationError(DECLARED_VIEW));
	}

	/**
	 * The rules of a command see its inputs and the value of its trigger. Another name is reported when
	 * the view is instantiated, not when the command is displayed.
	 */
	public void testRuleOfCommand() throws Exception {
		assertRuleChecked("<panel><commands><generic-command inputs='ticket'>%s</generic-command></commands></panel>",
			"$ticket");
		assertRuleChecked("<table rows='[]' activate-as='ticket'><columns/><row-commands>" + "<command class='"
			+ GenericViewCommand.class.getName() + "' inputs='mode'>%s</command></row-commands></table>",
			"$ticket == $mode");
		assertRuleChecked("<table rows='[]'><columns/><on-activate class='" + GenericViewCommand.class.getName()
			+ "'>%s</on-activate></table>", "$row");
	}

	/** The rules of an element see the values the element supplies. */
	public void testRuleOfElement() throws Exception {
		assertRuleChecked("<form input='ticket'>%s</form>", FormElement.Config.EDIT_EXECUTABILITY, "$ticket");
	}

	/** A rule checking arguments by their names must name defined ones. */
	public void testArgumentOfRule() throws Exception {
		String view = "<view><panel><commands><generic-command inputs='ticket'><executability>"
			+ "<null-input-disabled inputs='%s'/></executability></generic-command></commands></panel></view>";
		assertNull(inlineError(view.formatted("ticket")));
		assertError(inlineError(view.formatted("undefined")), "'undefined'");
	}

	private static void assertRuleChecked(String content, String defined) throws Exception {
		assertRuleChecked(content, ExecutabilityConfig.EXECUTABILITY, defined);
	}

	private static void assertRuleChecked(String content, String property, String defined) throws Exception {
		String view = "<view>" + content.formatted(
			"<" + property + "><disabled-if expr='EXPR'/></" + property + ">") + "</view>";
		assertNull(inlineError(view.replace("EXPR", defined)));
		assertError(inlineError(view.replace("EXPR", "[" + defined + ", $undefined]")), "$undefined");
	}

	private static void assertError(String error, String expected) {
		assertNotNull("The undefined name must be reported.", error);
		assertTrue(error, error.contains(expected));
	}

	private static String inlineError(String view) throws Exception {
		return instantiationError(CharacterContents.newContent(view, "inline.view.xml"));
	}

	private static String instantiationError(String view) throws Exception {
		return instantiationError(new ClassRelativeBinaryContent(TestViewScriptVariables.class, view));
	}

	private static String instantiationError(Content view) throws Exception {
		ViewElement.Config config = ViewLoader.parseConfig(List.of(view));
		BufferingProtocol log = new BufferingProtocol();
		DefaultInstantiationContext context = new DefaultInstantiationContext(log);
		ThreadContext.inSystemContext(TestViewScriptVariables.class, () -> context.getInstance(config));
		return log.hasErrors() ? log.getError() : null;
	}

	/**
	 * The test suite, with the services {@link test.com.top_logic.layout.view.TestLoadViews}
	 * instantiates views with.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestViewScriptVariables.class,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
