/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.navigation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.CloseDialogAction;
import com.top_logic.layout.view.command.ConfirmAction;
import com.top_logic.layout.view.command.ConfirmedContinuation;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.InterruptibleViewAction;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.layout.view.navigation.DisplayTargets;
import com.top_logic.layout.view.navigation.ObjectNavigation;
import com.top_logic.layout.view.navigation.ShowViewAction;
import com.top_logic.layout.view.navigation.ShowViewsAction;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link ShowViewAction} and {@link ShowViewsAction} displaying the views a command chain
 * names, with the values they compute from what the chain carries.
 *
 * <p>
 * The chain's value is a text here, which nothing declares a display target for: what is displayed
 * and what its channels receive is decided by the action alone.
 * </p>
 */
public class TestShowViewAction extends AbstractNavigationTest {

	/** Name of the argument the command chain carries. */
	private static final String ARGUMENT = "input";

	/** The value the command chain carries. */
	private static final String INPUT = "alpha";

	/** Displays the {@link #ITEM_VIEW} with the value of the chain. */
	private static final String SHOW_ITEM = """
		<show-view view="nav-item.view.xml">
			<bind channel="item"/>
		</show-view>
		""";

	/** The values the chains of this test settled with. */
	private final List<Object> _completions = new ArrayList<>();

	/**
	 * Displaying a view opens the tab holding it and writes the values its bindings compute.
	 */
	public void testShowViewWritesItsBindings() throws ConfigurationException {
		run(action("""
			<show-view view="nav-item.view.xml">
				<bind channel="item"
					expr="$input + '!'"
				/>
				<bind channel="raw"/>
			</show-view>
			"""));

		assertEquals("The tab holding the view is displayed.", TAB_SECOND, activeTab());
		ViewContext instance = instanceOf(ITEM_VIEW, TAB_SECOND);
		assertEquals("The channel received what its expression computed from the chain's value.",
			INPUT + "!", channelOf(instance, ITEM_CHANNEL));
		assertEquals("Without an expression, the chain's value is what the channel receives.",
			INPUT, channelOf(instance, RAW_CHANNEL));
		assertEquals("The chain continued with the value it had, not with what was displayed.",
			List.of(INPUT), _completions);
	}

	/**
	 * A view that only a drilled-down frame holds is revealed on its tab of the frame.
	 *
	 * <p>
	 * The frame is pushed by the show before it, and the view sits at no place within the window,
	 * so it is found solely by looking within that frame.
	 * </p>
	 */
	public void testShowViewsFindsTheViewInsideTheFrame() throws ConfigurationException {
		run(action("""
			<show-views>
				<show view="nav-home.view.xml"/>
				<show frame="frame"/>
				<show view="nav-detail.view.xml">
					<bind channel="item"/>
				</show>
			</show-views>
			"""));

		assertEquals("The tab holding the stack is displayed.", TAB_STACK, activeTab());
		assertEquals("The frame alone was pushed: the view it holds was revealed within it, not"
			+ " drilled down to as a further frame.", List.of(FRAME_VIEW), pushedViews());
		assertEquals("The tab of the frame holding the view is displayed.",
			FRAME_TAB_INNER, frameActiveTab());
		assertEquals("The view on that tab received the chain's value.",
			INPUT, itemOf(frameInstance(DETAIL_VIEW, FRAME_TAB_INNER)));
		assertEquals("The chain continued with the value it had.", List.of(INPUT), _completions);
	}

	/**
	 * A binding naming a channel the view does not declare is reported.
	 */
	public void testUnknownChannelIsReported() throws ConfigurationException {
		ViewAction action = action("""
			<show-view view="nav-item.view.xml">
				<bind channel="missing"/>
			</show-view>
			""");

		try {
			run(action);
			fail("The view declares no channel 'missing'.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("missing"));
		}
	}

	/**
	 * A command of a dialog showing a view of the page closes the dialog, and an explicit close after
	 * it closes no further one.
	 */
	public void testCloseDialogAfterShowViewClosesNoOther() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		int[] seen = new int[1];
		ViewAction openNext = (context, value) -> {
			seen[0] = openDialogs();
			openDialog(_root, ORPHAN_VIEW);
			return value;
		};

		command(action(SHOW_ITEM), openNext, action("<close-dialog/>")).execute(dialog, args(INPUT));

		assertEquals("The show closed the dialog.", 0, seen[0]);
		assertEquals(INPUT, itemOf(TAB_SECOND));
		assertEquals("Only the dialog of the command is closed.", List.of(DIALOG_VIEW), _closed);
		assertEquals(1, openDialogs());
	}

	/**
	 * Without a show before it, an explicit close closes the dialog of the command.
	 */
	public void testCloseDialogClosesItsDialog() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);

		command(action("<close-dialog/>")).execute(dialog, args(INPUT));

		assertEquals(List.of(DIALOG_VIEW), _closed);
	}

	/**
	 * The command of a dialog waits while the user is asked about the input of the dialog, which
	 * keeps the dialog open. The answer hands the command back, so that the dialog can be closed and
	 * the command goes on.
	 */
	public void testCommandOfDialogAsksAndCloses() throws ConfigurationException {
		assertAsksAndCloses(action(SHOW_ITEM));
	}

	/**
	 * The same holds for a show within another action, a branch for instance.
	 */
	public void testNestedShowAsksAndCloses() throws ConfigurationException {
		ViewAction show = action(SHOW_ITEM);
		assertAsksAndCloses(new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				ViewActionChain.nest(context, List.of(show), args(input), continuation);
			}
		});
	}

	/**
	 * The same holds for an action that asked the user something else before, whose continuation checks
	 * the command again after the answer.
	 */
	public void testConfirmedContinuationAsksAndCloses() throws ConfigurationException {
		ViewAction show = action(SHOW_ITEM);
		assertAsksAndCloses(new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				ActionArguments arguments = args(input);
				show.execute(context, arguments, new ConfirmedContinuation(arguments, continuation));
			}
		});
	}

	/**
	 * A command of a dialog that is confirmed first asks about the input of the dialog after that, and
	 * then leaves the dialog.
	 */
	public void testConfirmedCommandOfDialogAsksAndCloses() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");

		command(action("<confirm expr=\"'Really?'\"/>"), action(SHOW_ITEM), complete()).execute(dialog, args(INPUT));
		assertEquals("The first question is not about the input.", List.of(), asked());
		assertEquals(TAB_FIRST, activeTab());

		answerYes();
		assertEquals(List.of("dialog"), asked());
		assertEquals(TAB_FIRST, activeTab());

		answerDiscard();
		assertTrue(input._discarded);
		assertEquals(0, openDialogs());
		assertEquals(INPUT, itemOf(TAB_SECOND));
		assertEquals("The command went on.", List.of(INPUT), _completions);
	}

	private void assertAsksAndCloses(ViewAction show) {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");

		command(show, complete()).execute(dialog, args(INPUT));

		assertEquals(List.of("dialog"), asked());
		assertFalse("The command waits.", dialog.getScope(DialogScope.class).handle().isClosable());
		assertEquals(List.of(), _completions);

		answerSave();

		assertTrue(input._saved);
		assertEquals(0, openDialogs());
		assertEquals(TAB_SECOND, activeTab());
		assertEquals(INPUT, itemOf(TAB_SECOND));
		assertEquals("The command went on.", List.of(INPUT), _completions);
	}

	/**
	 * Cancelling the question ends the command, and the dialog can be used and closed as before.
	 */
	public void testCommandOfDialogCancelled() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Input input = enter(dialog, "dialog");

		command(action(SHOW_ITEM), complete()).execute(dialog, args(INPUT));
		answerCancel();

		assertEquals(TAB_FIRST, activeTab());
		assertTrue(input.isDirty());
		assertEquals(List.of(), _closed);
		assertTrue(dialog.getScope(DialogScope.class).handle().isClosable());
		assertEquals(List.of(), _completions);
	}

	/**
	 * While another command of the dialog is running, the dialog must stay, so the view is not shown.
	 */
	public void testRunningCommandOfDialogRefuses() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		Continuation[] held = new Continuation[1];
		command(new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				held[0] = continuation;
			}
		}).execute(dialog, args(INPUT));

		GenericViewCommand show = command(action(SHOW_ITEM), complete());
		try {
			show.execute(dialog, args(INPUT));
			fail("The dialog runs a command.");
		} catch (TopLogicException expected) {
			assertEquals(I18NConstants.ERROR_DIALOG_COMMAND_RUNNING, expected.getErrorKey());
		}
		assertEquals(TAB_FIRST, activeTab());
		assertEquals(1, openDialogs());
		assertEquals(List.of(), _completions);

		held[0].resume(INPUT);
		show.execute(dialog, args(INPUT));
		assertEquals(0, openDialogs());
		assertEquals(List.of(INPUT), _completions);
	}

	/**
	 * A view shown as a dialog lies on top of the dialog the command belongs to.
	 */
	public void testShowViewAsDialogClosesNothing() throws ConfigurationException {
		withDialogs();
		ViewContext dialog = openDialog(_root, DIALOG_VIEW);
		enter(dialog, "dialog");

		command(action("""
			<show-view dialog="true"
				view="nav-orphan.view.xml"
			>
				<bind channel="item"/>
			</show-view>
			"""), complete()).execute(dialog, args(INPUT));

		assertEquals(2, openDialogs());
		assertEquals(List.of(), _closed);
		assertEquals(List.of(INPUT), _completions);
	}

	/** An action recording that the command got that far. */
	private ViewAction complete() {
		return (context, value) -> {
			_completions.add(value);
			return value;
		};
	}

	/** A command running the given actions, as the button of a dialog does. */
	private static GenericViewCommand command(ViewAction... actions) {
		return new GenericViewCommand(List.of(actions));
	}

	/**
	 * Displaying views needs a view to display.
	 */
	public void testShowViewsNeedsAView() {
		assertRejected("<show-views/>", ShowViewsAction.Config.SHOWS);
	}

	/**
	 * Displaying a view needs the view or the frame to display, and not both.
	 */
	public void testShowViewNeedsViewOrFrame() {
		assertRejected("<show-view/>");
		assertRejected("<show-view view='nav-item.view.xml' frame='frame'/>");
	}

	/**
	 * Asserts that the given action configuration is rejected.
	 */
	private void assertRejected(String xml) {
		try {
			action(xml);
			fail("The configuration '" + xml + "' must be rejected.");
		} catch (ConfigurationException | RuntimeException expected) {
			// Expected.
		}
	}

	/**
	 * Displaying an object where its type belongs still needs a model object.
	 */
	public void testShowObjectNeedsAModelObject() {
		try {
			ObjectNavigation.show(_root, new DisplayTargets(List.of(), () -> null), INPUT, new Recorder());
			fail("A text has no type declaring where it is displayed.");
		} catch (TopLogicException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains(INPUT));
		}
	}

	/**
	 * Asserts that the given action configuration is rejected, naming the property it lacks.
	 */
	private void assertRejected(String xml, String property) {
		try {
			action(xml);
			fail("The configuration '" + xml + "' lacks the property '" + property + "'.");
		} catch (ConfigurationException | RuntimeException expected) {
			String message = String.valueOf(expected.getMessage());
			assertTrue(message, message.toLowerCase().contains(property));
		}
	}

	/**
	 * Runs the given action as the only action of a command chain over the window's root display.
	 */
	private void run(ViewAction action) {
		ViewActionChain.run(_root, List.of(action), args(INPUT), _completions::add);
	}

	/**
	 * The action the given configuration describes.
	 *
	 * @param xml
	 *        The action as it is written within a command.
	 * @return The configured action, ready to run in a chain.
	 */
	private static ViewAction action(String xml) throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(ShowViewAction.Config.TAG_NAME,
			TypedConfiguration.getConfigurationDescriptor(ShowViewAction.Config.class));
		descriptors.put(ShowViewsAction.Config.TAG_NAME,
			TypedConfiguration.getConfigurationDescriptor(ShowViewsAction.Config.class));
		descriptors.put("confirm",
			TypedConfiguration.getConfigurationDescriptor(ConfirmAction.Config.class));
		descriptors.put("close-dialog",
			TypedConfiguration.getConfigurationDescriptor(CloseDialogAction.Config.class));

		DefaultInstantiationContext context = new DefaultInstantiationContext(TestShowViewAction.class);
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml, "action"));
		PolymorphicConfiguration<?> config = (PolymorphicConfiguration<?>) reader.read();
		context.checkErrors();

		ViewAction result = (ViewAction) ActionScope.single(ARGUMENT).bind(context).getInstance(config);
		context.checkErrors();
		return result;
	}

	/**
	 * Test suite requiring a knowledge base and the application model, which the TL-Script of a
	 * binding is compiled against.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestShowViewAction.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

	/** The given value as the single argument of a chain. */
	private static ActionArguments args(Object value) {
		return ActionArguments.of(ARGUMENT, value);
	}
}
