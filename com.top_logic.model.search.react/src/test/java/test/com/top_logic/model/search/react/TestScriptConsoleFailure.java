/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.SnackbarState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;

/**
 * Tests that the message about a script the console failed to evaluate is displayed until the next
 * evaluation only, whichever command of the console performs it.
 */
public class TestScriptConsoleFailure extends AbstractSearchExpressionTest {

	private static final String VIEW = "admin/development/script-console.view.xml";

	/** The channel of the {@link #VIEW} holding the entered script. */
	private static final String SCRIPT = "script";

	/** The channel of the {@link #VIEW} holding the result of the script. */
	private static final String RESULT = "result";

	private static final String UNKNOWN_FUNCTION = "list(1).firstElem()";

	private static final String SYNTAX_ERROR = "list(1";

	private ReactControl _view;

	private ReactSnackbarControl _snackbar;

	private ErrorSink _sink;

	/** The commands evaluating the script without and with committing its changes. */
	private List<ReactButtonControl> _buttons;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		DefaultReactContext window =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_snackbar = new ReactSnackbarControl(window, "", Variant.INFO, () -> {
			// Ignore.
		});
		_sink = _snackbar.asErrorSink();
		_view = (ReactControl) ViewLoader.loadView(ViewLoader.fullPath(VIEW))
			.createControl(new DefaultViewContext(window));
		attach(_view);
		_buttons = new ArrayList<>();
		collectButtons(_view);
		assertEquals(2, _buttons.size());
	}

	@Override
	protected void tearDown() throws Exception {
		_view.cleanupTree();
		_view = null;
		_snackbar = null;
		_sink = null;
		_buttons = null;
		super.tearDown();
	}

	/** A successful evaluation takes back the message about the failure before. */
	public void testMessageDisappearsWithTheNextResult() throws Exception {
		for (String failing : List.of(UNKNOWN_FUNCTION, SYNTAX_ERROR)) {
			for (ReactButtonControl first : _buttons) {
				for (ReactButtonControl second : _buttons) {
					evaluate(first, failing);
					assertTrue(failing, displayed());
					assertNull(result());

					evaluate(second, "1 + 1");
					assertFalse(failing, displayed());
					assertEquals(2.0, result());
				}
			}
		}
	}

	/** A result that is empty takes back the message as well. */
	public void testMessageDisappearsWithAnEmptyResult() throws Exception {
		evaluate(_buttons.get(0), UNKNOWN_FUNCTION);
		evaluate(_buttons.get(0), "null");
		assertFalse(displayed());
	}

	/** The next failure is displayed at once instead of waiting behind the message before. */
	public void testNextFailureReplacesTheMessage() throws Exception {
		evaluate(_buttons.get(0), UNKNOWN_FUNCTION);
		Object first = message();
		evaluate(_buttons.get(0), SYNTAX_ERROR);
		assertTrue(displayed());
		assertFalse(first.equals(message()));

		evaluate(_buttons.get(0), "1 + 1");
		assertFalse(displayed());
	}

	/** Runs the command like the click on its button, reporting its failure as the servlet does. */
	private void evaluate(ReactButtonControl button, String script) {
		context().resolveChannel(new ChannelRef(SCRIPT)).set(script);
		try {
			button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of());
		} catch (RuntimeException ex) {
			CommandErrors.show(_sink, ex);
		}
	}

	private Object result() {
		return context().resolveChannel(new ChannelRef(RESULT)).get();
	}

	private ViewContext context() {
		return contextOf(_view);
	}

	private static ViewContext contextOf(ReactControl control) {
		if (control.getReactContext() instanceof ViewContext context && context.hasChannel(SCRIPT)) {
			return context;
		}
		for (ReactControl child : control.displayedChildren()) {
			ViewContext result = contextOf(child);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private boolean displayed() throws Exception {
		return Boolean.TRUE.equals(state().get(SnackbarState.VISIBLE__PROP));
	}

	private Object message() throws Exception {
		return state().get(SnackbarState.CONTENT__PROP);
	}

	private Map<?, ?> state() throws Exception {
		return (Map<?, ?>) JSON.fromString(_snackbar.stateAsJSON());
	}

	private static void attach(ReactControl control) {
		control.attach();
		control.displayedChildren().forEach(TestScriptConsoleFailure::attach);
	}

	private void collectButtons(ReactControl control) {
		if (control instanceof ReactButtonControl button) {
			_buttons.add(button);
		}
		control.displayedChildren().forEach(this::collectButtons);
	}

	/**
	 * Test suite with the services the view needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestScriptConsoleFailure.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(TypeIndex.Module.INSTANCE,
				FieldControlService.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE, ThemeFactory.Module.INSTANCE)));
	}

}
