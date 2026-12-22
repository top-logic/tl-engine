/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.tools.ChatCommandTool;
import com.top_logic.ai.chat.view.fixture.I18NConstants;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.OpenViewWindowAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.tools.model.AgentObjectFormat;
import com.top_logic.ai.core.tools.refusal.messages.ApplicationRefusal;
import com.top_logic.ai.core.tools.refusal.messages.Reason;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * What the page command tools run in a page, and what they refuse.
 *
 * <p>
 * The test drives the real path, as {@link TestPresentTool} does: a real sub-session displayed by a
 * live browser window of a logged-in session, and a real {@link ChatConversationControl} built from
 * a {@code <chat-conversation>} with {@code <agent-commands>}. What stands in for the browser's
 * dialogs is the {@link DialogManager} of the window's queue.
 * </p>
 */
public class TestPageCommandTool extends BasicTestCase {

	/** The dialog the command of the fixture opens. */
	private static final String DIALOG = "test-agent-command-dialog.view.xml";

	/** The command of the fixture's page that opens {@link #DIALOG}. */
	private static final String OPEN = "connectGit";

	/** What {@link #OPEN} does, as the page tells the model. */
	private static final String OPEN_DESCRIPTION = "Opens the form for the access token of a git connection.";

	/** A command of the fixture's page that opens {@link #DIALOG} in a window of its own. */
	private static final String OPEN_WINDOW = "openConnectionWindow";

	/** The singleton key of the window {@link #OPEN_WINDOW} opens. */
	private static final String WINDOW_KEY = "git-connection";

	/** A command of the fixture's page whose executability says no. */
	private static final String LOCKED = "lockedCommand";

	/** The reason {@link #LOCKED} gives. */
	private static final String LOCKED_REASON = "The connection is locked by another user.";

	/**
	 * A command of the fixture's page whose executability says no with the resource key
	 * {@link I18NConstants#CONNECTION_BEING_CHECKED}, see {@link BeingChecked}.
	 */
	private static final String CHECKING = "checkingCommand";

	/**
	 * A command of the fixture's page that takes an object as parameter {@link #OBJECT} and writes
	 * it to {@link #SHOWN}.
	 */
	private static final String SHOW = "showObject";

	/** The object parameter of {@link #SHOW} and {@link #GUARDED}. */
	private static final String OBJECT = "object";

	/** What {@link #OBJECT} is, as the page tells the model. */
	private static final String OBJECT_DESCRIPTION = "The object to show.";

	/**
	 * A command of the fixture's page that takes one of the {@link Tabs} as mandatory parameter
	 * {@link #TAB} and writes it to {@link #SHOWN}.
	 */
	private static final String OPEN_TAB = "openTab";

	/** The text parameter of {@link #OPEN_TAB}. */
	private static final String TAB = "tab";

	/** What {@link #TAB} is, as the page tells the model. */
	private static final String TAB_DESCRIPTION = "The tab to open.";

	/** A command of the fixture's page that takes an object and whose rule refuses every object. */
	private static final String GUARDED = "guardedCommand";

	/** The reason {@link #GUARDED} gives for an object. */
	private static final String GUARDED_REASON = "This object cannot be shown here.";

	/** The channel of the fixture's page the chains of {@link #SHOW} and {@link #GUARDED} write. */
	private static final String SHOWN = "shown";

	private static final String WINDOW = "pageCommandWindow";

	private static Person user;

	private ChatCommandTool _tool;

	private LiveWindow _window;

	private ChatConversationControl _conversation;

	private Dialogs _dialogs;

	private DefaultViewChannel _shown;

	private File _webapp;

	private FileManager _fileManagerBefore;

	private Person _previousAccount;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousAccount = subSession().getPerson();
		subSession().setPerson(PersonManager.getManager().getRoot());
		if (user == null) {
			user = TestPerson.createPerson("commander");
		}
		_tool = new ChatCommandTool();
		_dialogs = new Dialogs();
		_shown = new DefaultViewChannel(SHOWN);

		// The dialog view, on top of the files the application has.
		_webapp = Files.createTempDirectory("tl-agent-commands").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		Files.writeString(new File(views, DIALOG).toPath(),
			"<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n<view>\n\t<panel title=\"Git connection\"/>\n</view>\n",
			StandardCharsets.UTF_8);
		_fileManagerBefore = FileManager.getInstance();
		List<Path> paths = new ArrayList<>();
		paths.add(_webapp.toPath());
		paths.addAll(_fileManagerBefore.getPaths());
		FileManager.setInstance(MultiFileManager.createMultiFileManager(paths));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_conversation != null) {
			_conversation.cleanupTree();
			_conversation = null;
		}
		if (_window != null) {
			_window.close();
			_window = null;
		}
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);
		subSession().setPerson(_previousAccount);
		super.tearDown();
	}

	/**
	 * A command the page lists opens its dialog in the window of the run, and the tools list it with
	 * its description.
	 */
	public void testACommandOpensItsDialogInTheRunsWindow() throws Exception {
		displayPage();
		Tool run = tool(ChatCommandTool.RUN_TOOL);
		assertNull("A page that lists a command is offered the tool.", run.unavailableReason(context()));

		String listed = _tool.pageCommands(context());
		assertSays("- " + OPEN + ": " + OPEN_DESCRIPTION, listed);
		assertSays("- " + LOCKED + ": ", listed);
		assertSays("- " + OPEN + ": " + OPEN_DESCRIPTION + " Takes no arguments.", listed);
		assertSays("- " + SHOW + ": Shows an object. Its '" + ChatCommandTool.ARG_ARGUMENTS + "': {", listed);
		assertSays(OBJECT_DESCRIPTION, listed);

		String result = _tool.runPageCommand(OPEN, null, context());

		assertSays("The command '" + OPEN + "' ran", result);
		assertNotNull("The dialog is open in the run's window.", _dialogs._open);
	}

	/**
	 * A command whose chain opens a window of its own registers that window, opened from the window
	 * of the run.
	 */
	public void testACommandOpensAWindowFromTheRunsWindow() throws Exception {
		displayPage();
		ReactWindowRegistry registry = _window.registry();
		Set<String> before = new HashSet<>(registry.windowNames());

		String result = _tool.runPageCommand(OPEN_WINDOW, null, context());

		assertSays("The command '" + OPEN_WINDOW + "' ran", result);
		Set<String> opened = new HashSet<>(registry.windowNames());
		opened.removeAll(before);
		assertEquals("Exactly one window is opened: " + opened, 1, opened.size());
		WindowEntry window = registry.getWindow(opened.iterator().next());
		assertEquals("The window is opened from the run's window.", WINDOW, window.getOpenerWindowId());
		assertEquals(WINDOW_KEY, window.getOptions().getSingletonKey());
		assertNull("No dialog is opened.", _dialogs._open);
	}

	/** A name the page does not list is refused, and the refusal says which names exist. */
	public void testAnUnlistedNameIsRefused() throws Exception {
		displayPage();

		String result = _tool.runPageCommand("deleteEverything", null, context());

		assertSays("offers no command 'deleteEverything'", result);
		assertSays(OPEN, result);
		assertNull("Nothing was opened.", _dialogs._open);
	}

	/**
	 * A run whose window does not display a chat listing a command is not offered the tools and is
	 * refused - and a run without a window says that it has no page.
	 */
	public void testARunWithoutTheElementIsRefused() throws Exception {
		Tool run = tool(ChatCommandTool.RUN_TOOL);
		Tool list = tool(ChatCommandTool.LIST_TOOL);
		assertSays("No page is attached", run.unavailableReason(context()));
		assertSays("No page is attached", _tool.runPageCommand(OPEN, null, context()));

		buildPage();
		assertSays("Built but not displayed.", "offers no command", run.unavailableReason(context()));
		assertSays("offers no command", list.unavailableReason(context()));
		assertSays("offers no command", _tool.runPageCommand(OPEN, null, context()));

		_conversation.attach();
		assertNull(run.unavailableReason(context()));

		_conversation.detach();
		assertSays("Left, not gone.", "offers no command", _tool.runPageCommand(OPEN, null, context()));
		assertNull("Nothing was opened.", _dialogs._open);
	}

	/** A command whose executability says no is refused with the reason its rule gives. */
	public void testANonExecutableCommandIsRefusedWithItsReason() throws Exception {
		displayPage();

		ApplicationRefusal refusal = refusal(_tool.runPageCommand(LOCKED, null, context()));

		assertEquals(LOCKED, refusal.getCommand());
		assertEquals(List.of(LOCKED_REASON), messages(refusal));
		assertNull("Its chain did not run.", _dialogs._open);
	}

	/**
	 * The reason a refused command gives is the application's text about the user: it reaches the
	 * model as the message of a structured refusal, in the language of the run's user.
	 */
	public void testTheReasonOfARefusalIsInTheUsersLanguage() throws Exception {
		displayPage();
		TLContext context = TLContext.getContext();
		Locale previous = context.getCurrentLocale();
		String result;
		try {
			context.setCurrentLocale(Locale.GERMAN);
			result = _tool.runPageCommand(CHECKING, null, context());
		} finally {
			context.setCurrentLocale(previous);
		}

		ApplicationRefusal refusal = refusal(result);
		assertEquals(CHECKING, refusal.getCommand());
		assertEquals(
			List.of(Resources.getInstance(Locale.GERMAN).getString(I18NConstants.CONNECTION_BEING_CHECKED)),
			messages(refusal));
		assertNull("Its chain did not run.", _dialogs._open);
	}

	/**
	 * The schema of a command's parameters lists which are mandatory and the values allowed for one
	 * with options.
	 */
	public void testTheListShowsTheSchemaOfTheParameters() throws Exception {
		displayPage();

		String listed = _tool.pageCommands(context());

		String line = listed.lines().filter(l -> l.startsWith("- " + OPEN_TAB + ":")).findFirst().orElseThrow();
		assertSays("\"required\":[\"" + TAB + "\"]", line);
		assertSays("\"enum\":[\"" + Tabs.OVERVIEW + "\",\"" + Tabs.DETAILS + "\"]", line);
		assertSays(TAB_DESCRIPTION, line);
	}

	/** A text parameter is an argument of its name in the command's chain. */
	public void testATextParameterIsAnArgumentOfTheChain() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(OPEN_TAB, Map.of(TAB, Tabs.DETAILS), context());

		assertSays("The command '" + OPEN_TAB + "' ran in the user's page", result);
		assertEquals("The chain saw the tab.", Tabs.DETAILS, _shown.get());
	}

	/** A missing mandatory parameter is refused; the command does not run. */
	public void testAMissingMandatoryParameterIsRefused() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(OPEN_TAB, null, context());

		assertSays("Nothing was run: ", result);
		assertSays("'" + TAB + "' is required", result);
		assertNull("The chain did not run.", _shown.get());
	}

	/** A value not among the options of its parameter is refused; the command does not run. */
	public void testAValueNotAmongTheOptionsIsRefused() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(OPEN_TAB, Map.of(TAB, "history"), context());

		assertSays("Nothing was run: ", result);
		assertSays("is not allowed", result);
		assertSays(Tabs.OVERVIEW, result);
		assertNull("The chain did not run.", _shown.get());
	}

	/** Arguments for a command without parameters are refused; the command does not run. */
	public void testArgumentsForACommandTakingNoneAreRefused() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(OPEN, Map.of(OBJECT, tid(user)), context());

		assertSays("Nothing was run: ", result);
		assertSays("takes no arguments", result);
		assertNull("Nothing was opened.", _dialogs._open);
	}

	/** An unknown parameter is refused, naming the ones the command takes. */
	public void testAnUnknownParameterIsRefused() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(OPEN_TAB, Map.of(TAB, Tabs.DETAILS, "color", "red"), context());

		assertSays("Unknown arguments: color", result);
		assertSays(TAB, result);
		assertNull("The chain did not run.", _shown.get());
	}

	/** An object parameter is passed by its id and is an argument of its name in the chain. */
	public void testAnObjectParameterIsAnArgumentOfTheChain() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(SHOW, Map.of(OBJECT, tid(user)), context());

		assertSays("The command '" + SHOW + "' ran in the user's page with ", result);
		assertSays(tid(user), result);
		assertSame("The chain processed the object.", user, _shown.get());
	}

	/**
	 * An object the user cannot read is refused like one that does not exist, and the command does
	 * not run.
	 */
	public void testAnUnreadableObjectIsRefused() throws Exception {
		displayPage();
		ToolContext run = new ToolContext(new TestPresentTool.RunAs(new TestPresentTool.NoReadSecurity()),
			ApprovalCallback.AUTO_APPROVE);

		String result = _tool.runPageCommand(SHOW, Map.of(OBJECT, tid(user)), run);

		assertSays("Nothing was run: ", result);
		assertNull("The chain did not run.", _shown.get());
	}

	/**
	 * The executability rules decide over the object the agent passes, and a refusal answers with
	 * their reason.
	 */
	public void testARuleRefusingTheObjectAnswersWithItsReason() throws Exception {
		displayPage();

		String result = _tool.runPageCommand(GUARDED, Map.of(OBJECT, tid(user)), context());

		ApplicationRefusal refusal = refusal(result);
		assertEquals(GUARDED, refusal.getCommand());
		assertEquals(List.of(GUARDED_REASON), messages(refusal));
		assertNull("Its chain did not run.", _shown.get());
	}

	// --- Fixture ---

	/** Builds the page and displays it. */
	private void displayPage() throws Exception {
		buildPage();
		_conversation.attach();
	}

	/**
	 * Builds the page in the window of the run - a {@code <chat-conversation>} listing a command
	 * opening a dialog, one opening it in a window, two that are never executable, one writing the object it takes to
	 * {@link #SHOWN}, one writing the tab it takes there, and one refusing every object - without
	 * displaying it.
	 */
	private void buildPage() throws Exception {
		_window = LiveWindow.open(user, WINDOW, subSession());
		ReactWindowRegistry registry = _window.registry();
		SSEUpdateQueue queue = registry.getOrCreateQueue(WINDOW);
		queue.setDialogManager(_dialogs);
		DefaultViewContext view = new DefaultViewContext(new DefaultReactContext("/app", WINDOW, queue, registry));
		view.registerChannel(SHOWN, _shown);
		_conversation = new ChatConversationControl(view, (ChatConversationElement.Config) TypedConfiguration.parse(
			CharacterContents.newContent(
				"<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatConversationElement.Config.class.getName() + "' " + ChatCommandDriver.ownInput(view) + ">"
					+ "<agent-commands>"
					+ "<agent-command name='" + OPEN + "' description='" + OPEN_DESCRIPTION + "'>"
					+ "<open-dialog dialog-view='" + DIALOG + "'/>"
					+ "</agent-command>"
					+ "<agent-command name='" + OPEN_WINDOW + "' description='Opens the git connection in a window.'>"
					+ "<" + OpenViewWindowAction.Config.TAG_NAME + " " + OpenViewWindowAction.Config.VIEW + "='"
					+ DIALOG + "' " + OpenViewWindowAction.Config.SINGLETON_KEY + "='" + WINDOW_KEY + "'/>"
					+ "</agent-command>"
					+ "<agent-command name='" + LOCKED + "' description='Never runs.'>"
					+ "<executability><disabled-if expr='\"" + LOCKED_REASON + "\"'/></executability>"
					+ "<open-dialog dialog-view='" + DIALOG + "'/>"
					+ "</agent-command>"
					+ "<agent-command name='" + CHECKING + "' description='Never runs either.'>"
					+ "<executability><rule class='" + BeingChecked.class.getName() + "'/></executability>"
					+ "<open-dialog dialog-view='" + DIALOG + "'/>"
					+ "</agent-command>"
					+ "<agent-command name='" + SHOW + "' description='Shows an object.'>"
					+ objectParameter()
					+ "<execute-script function='$" + OBJECT + "'>"
					+ "<with-result><write-channel name='" + SHOWN + "'/></with-result>"
					+ "</execute-script>"
					+ "</agent-command>"
					+ "<agent-command name='" + OPEN_TAB + "' description='Opens a tab.'"
					+ " label-expr='$" + TAB + "'>"
					+ "<parameters>"
					+ "<property name='" + TAB + "' type='String'>"
					+ "<label><en>Tab</en><tooltip><en>" + TAB_DESCRIPTION + "</en></tooltip></label>"
					+ "<mandatory/>"
					+ "<options fun='" + Tabs.class.getName() + "'/>"
					+ "</property>"
					+ "</parameters>"
					+ "<execute-script function='$" + TAB + "'>"
					+ "<with-result><write-channel name='" + SHOWN + "'/></with-result>"
					+ "</execute-script>"
					+ "</agent-command>"
					+ "<agent-command name='" + GUARDED + "' description='Shows no object.'>"
					+ objectParameter()
					+ "<executability><disabled-if expr='if($" + OBJECT + " != null, \"" + GUARDED_REASON
					+ "\")'/></executability>"
					+ "<execute-script function='$" + OBJECT + "'>"
					+ "<with-result><write-channel name='" + SHOWN + "'/></with-result>"
					+ "</execute-script>"
					+ "</agent-command>"
					+ "</agent-commands>"
					+ "</chat-conversation>")));
	}

	/** The declaration of the mandatory object parameter {@link #OBJECT}. */
	private static String objectParameter() {
		return "<parameters>"
			+ "<property name='" + OBJECT + "' type='" + TLObject.class.getName() + "'>"
			+ "<label><en>Object</en><tooltip><en>" + OBJECT_DESCRIPTION + "</en></tooltip></label>"
			+ "<mandatory/>"
			+ "<format value='" + AgentObjectFormat.class.getName() + "'/>"
			+ "</property>"
			+ "</parameters>";
	}

	/** A run of no particular account, which asks the chats of every account of the window. */
	private static ToolContext context() {
		return new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE);
	}

	private static String tid(Person person) {
		return person.tId().asString();
	}

	/** The tool of the given name as the agent's catalog holds it. */
	private Tool tool(String name) {
		for (Tool tool : AnnotatedTools.from(_tool)) {
			if (tool.name().equals(name)) {
				return tool;
			}
		}
		throw new AssertionError("No tool " + name + ".");
	}

	private static TLSubSessionContext subSession() {
		return TLContextManager.getSubSession();
	}

	/** The structured refusal the given answer of {@link ChatCommandTool#RUN_TOOL} is. */
	private static ApplicationRefusal refusal(String answer) throws IOException {
		ApplicationRefusal refusal = ApplicationRefusal.readApplicationRefusal(new JsonReader(new StringR(answer)));
		assertTrue("A refusal: " + answer, refusal.isRefused());
		return refusal;
	}

	/** The application's messages of the given refusal. */
	private static List<String> messages(ApplicationRefusal refusal) {
		return refusal.getReasons().stream().map(Reason::getText).toList();
	}

	/**
	 * The options of the parameter {@link #TAB}.
	 */
	public static class Tabs extends Function0<List<String>> {

		static final String OVERVIEW = "overview";

		static final String DETAILS = "details";

		@Override
		public List<String> apply() {
			return List.of(OVERVIEW, DETAILS);
		}
	}

	/**
	 * A rule that never lets its command run, giving the resource key
	 * {@link I18NConstants#CONNECTION_BEING_CHECKED} as its reason.
	 */
	public static class BeingChecked implements ViewExecutabilityRule {

		@Override
		public ExecutableState isExecutable(Object input) {
			return ExecutableState.createDisabledState(I18NConstants.CONNECTION_BEING_CHECKED);
		}
	}

	private static void assertSays(String expected, String actual) {
		assertSays(null, expected, actual);
	}

	private static void assertSays(String message, String expected, String actual) {
		assertNotNull((message == null ? "" : message + " ") + "Expected '" + expected + "', got nothing.", actual);
		assertTrue((message == null ? "" : message + " ") + "Expected '" + expected + "' in: " + actual,
			actual.contains(expected));
	}

	/**
	 * Stands in for the dialogs of the window, holding the one that was opened.
	 */
	private static class Dialogs implements DialogManager {

		ReactControl _open;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_open = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open = null;
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			throw new UnsupportedOperationException("Nothing is stacked on the dialog of these tests.");
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPageCommandTool.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatWindowService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
