/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.servlet;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.react.control.upload.UploadRecording;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.UpdateChainView;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ReactCommandAnswer;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.form.ReactFileChipsControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadParts;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.metrics.ActionMetrics;
import com.top_logic.layout.react.metrics.WindowMetrics;
import com.top_logic.layout.react.protocol.RouteRefusal;
import com.top_logic.layout.react.protocol.StateEvent;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.ReactServlet;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowModelEventService;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.util.CachePolicy;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.OperationResult;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Tests that the reply a {@link ReactCommandHandler} returns reaches the caller in the answer
 * {@link ReactServlet} writes for the command, how a failure of the command is answered, see
 * {@link ReactCommandAnswer}, the answer to a command whose control is not displayed, with and
 * without {@link ReactServlet#FIELD_IGNORE_STALE_UI}, the answer to a command without a window
 * name or with an empty window name, the answer to a report of a closed window without its
 * window, and the report of the display class of a window.
 */
public class TestCommandReply extends BasicTestCase {

	private static final String LOGIN_SERVLET = "lpServlet";

	private static final String REACT_SERVLET = "react";

	private static final String WINDOW = "vReply";

	private static final String OTHER_WINDOW = "vOther";

	private static final String UNKNOWN_WINDOW = "vUnknown";

	private static final String CONTROL_ID = "replier";

	private static final String GONE_CONTROL_ID = "gone";

	private static final String COMMAND = "create";

	private static final String ARG_NAME = "name";

	private ServletRunner _runner;

	private ServletUnitClient _client;

	private HttpSession _session;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_runner = new ServletRunner();
		_runner.registerServlet(LOGIN_SERVLET, PingServlet.class.getName());
		_runner.registerServlet(REACT_SERVLET + "/*", ReactServlet.class.getName());
		_client = _runner.newClient();
		_session = login();
	}

	@Override
	protected void tearDown() throws Exception {
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(_session);
		for (String window : List.of(WINDOW, OTHER_WINDOW)) {
			TLSubSessionContext subSession = sessionContext().getSubSession(window);
			if (subSession != null) {
				ThreadContextManager.inContext(subSession, () -> registry.windowClosed(window));
			}
		}
		ThreadContext.inSystemContext(TestCommandReply.class,
			() -> SessionService.getInstance().terminateSession(_session.getId()));
		_runner.shutDown();
		super.tearDown();
	}

	/**
	 * The fields of the reply arrive in the answer next to {@code success}.
	 */
	public void testReplyFieldsInAnswer() throws Exception {
		displayWindow(arguments -> RouteRefusal.create()
			.setRefused(true)
			.setCurrentUrl("/view/" + arguments.get(ARG_NAME)));

		InvocationContext invocation = postCommand(Map.of(ARG_NAME, "x"));

		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":true,\"refused\":true,\"currentUrl\":\"/view/x\"}",
			invocation.getServletResponse().getText());
	}

	/**
	 * A command whose handler replies nothing is answered with {@code success} alone.
	 */
	public void testNoReply() throws Exception {
		displayWindow(arguments -> null);

		InvocationContext invocation = postCommand(Map.of());

		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":true}", invocation.getServletResponse().getText());
	}

	/**
	 * A command for a control that is not displayed in a window that still has its controls is
	 * answered with {@link ReactServlet#ERROR_CODE_CONTROL_GONE}.
	 */
	public void testCommandToGoneControl() throws Exception {
		displayWindow(arguments -> null);
		// Lets the client read the body of an error answer.
		_client.setExceptionsThrownOnErrorStatus(false);

		InvocationContext invocation = postCommand(GONE_CONTROL_ID, Map.of());

		assertEquals(HttpServletResponse.SC_NOT_FOUND, invocation.getResponse().getStatus());
		Map<?, ?> answer = (Map<?, ?>) JSON.fromString(invocation.getServletResponse().getText());
		assertEquals(Boolean.FALSE, answer.get(ReactCommandAnswer.FIELD_SUCCESS));
		assertEquals(ReactServlet.ERROR_CODE_CONTROL_GONE, answer.get(ReactCommandAnswer.FIELD_ERROR_CODE));
	}

	/**
	 * A command declaring that it only tidies up is answered with success when its control is not
	 * displayed in a window that still has its controls.
	 */
	public void testTidyUpToGoneControl() throws Exception {
		displayWindow(arguments -> null);

		InvocationContext invocation = postCommand(GONE_CONTROL_ID, COMMAND, true);

		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":true}", invocation.getServletResponse().getText());
	}

	/**
	 * A command declaring that it only tidies up is answered with success in a window that displays
	 * no page, and the window is not reported as stale.
	 */
	public void testTidyUpToWindowWithoutPage() throws Exception {
		createWindow(WINDOW);
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.INFO), true);
		InvocationContext invocation;
		try {
			invocation = postCommand(GONE_CONTROL_ID, COMMAND, true);
		} finally {
			log.deactivate();
		}

		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":true}", invocation.getServletResponse().getText());
		assertEquals(List.of(), staleReports(log));
	}

	/**
	 * A command for a control of a window that displays no page is answered with
	 * {@link ReactServlet#ERROR_CODE_STALE_UI}, and the window is reported as stale.
	 */
	public void testCommandToWindowWithoutPage() throws Exception {
		createWindow(WINDOW);
		_client.setExceptionsThrownOnErrorStatus(false);
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.INFO), true);
		InvocationContext invocation;
		try {
			invocation = postCommand(GONE_CONTROL_ID, COMMAND, false);
		} finally {
			log.deactivate();
		}

		assertEquals(HttpServletResponse.SC_NOT_FOUND, invocation.getResponse().getStatus());
		assertErrorCode(ReactServlet.ERROR_CODE_STALE_UI, invocation);
		assertEquals(1, staleReports(log).size());
	}

	/**
	 * A field value flagged as tidy-up by the client is answered with success when its field is not
	 * displayed any more, without the flag it is answered with
	 * {@link ReactServlet#ERROR_CODE_CONTROL_GONE}: the server decides by the flag, not by the
	 * command name.
	 */
	public void testValueChangedToGoneControl() throws Exception {
		displayWindow(arguments -> null);
		_client.setExceptionsThrownOnErrorStatus(false);

		InvocationContext flagged = postCommand(GONE_CONTROL_ID, ReactFormFieldControl.CMD_VALUE_CHANGED, true);
		assertEquals(HttpServletResponse.SC_OK, flagged.getResponse().getStatus());
		assertEquals("{\"success\":true}", flagged.getServletResponse().getText());

		InvocationContext plain = postCommand(GONE_CONTROL_ID, ReactFormFieldControl.CMD_VALUE_CHANGED, false);
		assertEquals(HttpServletResponse.SC_NOT_FOUND, plain.getResponse().getStatus());
		assertErrorCode(ReactServlet.ERROR_CODE_CONTROL_GONE, plain);
	}

	/**
	 * A command declaring that it only tidies up still learns that the session does not know its
	 * window: the client loads such a page again for a field value.
	 */
	public void testTidyUpToUnknownWindow() throws Exception {
		displayWindow(arguments -> null);
		_client.setExceptionsThrownOnErrorStatus(false);

		InvocationContext invocation =
			postCommand(UNKNOWN_WINDOW, GONE_CONTROL_ID, ReactFormFieldControl.CMD_VALUE_CHANGED, true);

		assertEquals(HttpServletResponse.SC_BAD_REQUEST, invocation.getResponse().getStatus());
		assertErrorCode(ReactServlet.ERROR_CODE_STALE_UI, invocation);
	}

	/**
	 * A command without a window name is refused as a bad request, as the event stream and the poll
	 * refuse it. The answer has no {@link ReactServlet#ERROR_CODE_STALE_UI}, because the client did
	 * not send this request and must not load its page again. No error is logged.
	 */
	public void testCommandWithoutWindowName() throws Exception {
		displayWindow(arguments -> null);
		_client.setExceptionsThrownOnErrorStatus(false);
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		InvocationContext invocation;
		try {
			invocation = postCommand(null, CONTROL_ID, COMMAND, false);
		} finally {
			log.deactivate();
		}

		assertEquals(HttpServletResponse.SC_BAD_REQUEST, invocation.getResponse().getStatus());
		Map<?, ?> answer = (Map<?, ?>) JSON.fromString(invocation.getServletResponse().getText());
		assertEquals(Boolean.FALSE, answer.get(ReactCommandAnswer.FIELD_SUCCESS));
		assertEquals(ReactServlet.MISSING_WINDOW_NAME_MESSAGE, answer.get(ReactCommandAnswer.FIELD_ERROR));
		assertNull(answer.get(ReactCommandAnswer.FIELD_ERROR_CODE));
		assertEquals(List.of(), log.getLogEntries());
	}

	/**
	 * A command with an empty window name is answered with {@link ReactServlet#ERROR_CODE_STALE_UI}:
	 * the client loads its page again.
	 */
	public void testCommandWithEmptyWindowName() throws Exception {
		displayWindow(arguments -> null);
		_client.setExceptionsThrownOnErrorStatus(false);

		InvocationContext invocation = postCommand("", CONTROL_ID, COMMAND, false);

		assertEquals(HttpServletResponse.SC_BAD_REQUEST, invocation.getResponse().getStatus());
		assertErrorCode(ReactServlet.ERROR_CODE_STALE_UI, invocation);
	}

	/**
	 * A report of a closed or unloaded window without the argument {@code windowId} and without a
	 * window name is answered with success. It closes no window of the session and logs no error.
	 */
	public void testWindowClosedWithoutWindowId() throws Exception {
		displayWindow(arguments -> null);
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.ERROR, Level.FATAL), true);
		InvocationContext closed;
		InvocationContext unloaded;
		try {
			closed = postCommand(null, "", "windowClosed", Map.of(), false);
			unloaded = postCommand(null, "", "windowClosed", Map.of("unload", Boolean.TRUE), false);
		} finally {
			log.deactivate();
		}

		assertEquals(HttpServletResponse.SC_OK, closed.getResponse().getStatus());
		assertEquals("{\"success\":true}", closed.getServletResponse().getText());
		assertEquals(HttpServletResponse.SC_OK, unloaded.getResponse().getStatus());
		assertEquals("{\"success\":true}", unloaded.getServletResponse().getText());
		assertNotNull(ReactWindowRegistry.forSession(_session).getQueue(WINDOW));
		assertEquals(List.of(), log.getLogEntries());
	}

	/**
	 * The report of a copied text is taken up by its window, and refused with a missing argument and
	 * for an unknown window.
	 */
	public void testCopyTextOutcome() throws Exception {
		displayWindow(arguments -> null);
		_client.setExceptionsThrownOnErrorStatus(false);
		String command = "copyTextOutcome";
		Map<String, Object> outcome = Map.of("key", "k", "copied", Boolean.TRUE);

		InvocationContext accepted = postCommand(WINDOW, "", command, outcome, false);
		assertEquals(HttpServletResponse.SC_OK, accepted.getResponse().getStatus());
		assertEquals("{\"success\":true}", accepted.getServletResponse().getText());

		InvocationContext incomplete = postCommand(WINDOW, "", command, Map.of("key", "k"), false);
		assertEquals(HttpServletResponse.SC_BAD_REQUEST, incomplete.getResponse().getStatus());

		InvocationContext unknown = postCommand(UNKNOWN_WINDOW, "", command, outcome, false);
		assertEquals(HttpServletResponse.SC_BAD_REQUEST, unknown.getResponse().getStatus());
	}

	/**
	 * The report of the display class changes the window it names and no other one of the session.
	 */
	public void testReportDisplayClass() throws Exception {
		createWindow(WINDOW);
		createWindow(OTHER_WINDOW);

		assertAccepted(reportDisplayClass(WINDOW, Map.of("displayClass", "compact")));
		assertSame(DisplayClass.COMPACT, displayModel(WINDOW).getDisplayClass());
		assertSame(DisplayClass.REGULAR, displayModel(OTHER_WINDOW).getDisplayClass());

		assertAccepted(reportDisplayClass(OTHER_WINDOW, Map.of("displayClass", "compact")));
		assertAccepted(reportDisplayClass(WINDOW, Map.of("displayClass", "regular")));
		assertSame(DisplayClass.REGULAR, displayModel(WINDOW).getDisplayClass());
		assertSame(DisplayClass.COMPACT, displayModel(OTHER_WINDOW).getDisplayClass());
	}

	/**
	 * An unknown or missing display class is refused and leaves the one of the window as it is.
	 */
	public void testReportUnknownDisplayClass() throws Exception {
		createWindow(WINDOW);
		_client.setExceptionsThrownOnErrorStatus(false);
		assertAccepted(reportDisplayClass(WINDOW, Map.of("displayClass", "compact")));

		for (Map<String, Object> arguments : List.<Map<String, Object>> of(
			Map.of("displayClass", "COMPACT"), Map.of("displayClass", "HUGE"), Map.of("displayClass", 1), Map.of())) {
			InvocationContext refused = reportDisplayClass(WINDOW, arguments);
			assertEquals(HttpServletResponse.SC_BAD_REQUEST, refused.getResponse().getStatus());
			assertErrorCode(null, refused);
			assertSame(DisplayClass.COMPACT, displayModel(WINDOW).getDisplayClass());
		}
	}

	/**
	 * A page whose window the session does not know, because the session was replaced, is told to load
	 * itself again, after which it reports its display class to the new session.
	 */
	public void testReportDisplayClassToUnknownWindow() throws Exception {
		_client.setExceptionsThrownOnErrorStatus(false);

		InvocationContext unknown = reportDisplayClass(UNKNOWN_WINDOW, Map.of("displayClass", "compact"));

		assertEquals(HttpServletResponse.SC_BAD_REQUEST, unknown.getResponse().getStatus());
		assertErrorCode(ReactServlet.ERROR_CODE_STALE_UI, unknown);
	}

	/**
	 * The report of the display class is no step of a recorded script.
	 */
	public void testReportDisplayClassIsNotRecorded() throws Exception {
		createWindow(WINDOW);
		SSEUpdateQueue queue = ReactWindowRegistry.forSession(_session).getOrCreateQueue(WINDOW);
		queue.getRecorder().start();

		assertAccepted(reportDisplayClass(WINDOW, Map.of("displayClass", "compact")));

		assertEquals(List.of(), queue.getRecorder().steps());
	}

	/**
	 * A control failing to follow the display class does not keep the window from having it; the
	 * failure is in the answer, without error status.
	 */
	public void testFailureFollowingDisplayClass() throws Exception {
		createWindow(WINDOW);
		displayModel(WINDOW).addListener(DisplayClassModel.DISPLAY_CLASS, (sender, oldValue, newValue) -> {
			throw new TopLogicException(ResKey.text("No presentation."));
		});

		InvocationContext failed = reportDisplayClass(WINDOW, Map.of("displayClass", "compact"));

		assertEquals(HttpServletResponse.SC_OK, failed.getResponse().getStatus());
		assertEquals("{\"success\":false,\"error\":\"No presentation.\"}", failed.getServletResponse().getText());
		assertSame(DisplayClass.COMPACT, displayModel(WINDOW).getDisplayClass());
	}

	/**
	 * A window its opener has opened again is built anew by the page that loads next; the other
	 * windows are left alone.
	 */
	public void testWindowReopened() throws Exception {
		createWindow(WINDOW);
		createWindow(OTHER_WINDOW);
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(_session);
		registry.windowUnloaded(OTHER_WINDOW, null);

		assertAccepted(reportReopened(Map.of("windowId", OTHER_WINDOW)));

		assertTrue(registry.getWindow(OTHER_WINDOW).isRebuildRequested());
		assertEquals(0, registry.getWindow(OTHER_WINDOW).getUnloadedAt());
		assertFalse(registry.getWindow(WINDOW).isRebuildRequested());
	}

	/**
	 * A window the session does not know cannot be opened again. The page reporting it is valid and is
	 * not told to load itself again.
	 */
	public void testUnknownWindowReopened() throws Exception {
		createWindow(WINDOW);
		_client.setExceptionsThrownOnErrorStatus(false);

		for (Map<String, Object> arguments : List.<Map<String, Object>> of(Map.of("windowId", UNKNOWN_WINDOW), Map.of())) {
			InvocationContext refused = reportReopened(arguments);
			assertEquals(HttpServletResponse.SC_BAD_REQUEST, refused.getResponse().getStatus());
			assertErrorCode(null, refused);
		}
		assertNull("The window is not created.",
			ReactWindowRegistry.forSession(_session).getWindow(UNKNOWN_WINDOW));
		assertFalse(ReactWindowRegistry.forSession(_session).getWindow(WINDOW).isRebuildRequested());
	}

	/**
	 * A window of another session is unknown to this one and stays as it is.
	 */
	public void testWindowOfOtherSessionReopened() throws Exception {
		createWindow(WINDOW);
		_client.setExceptionsThrownOnErrorStatus(false);
		ReactWindowRegistry other = new ReactWindowRegistry("otherSession");
		other.getOrCreateQueue(UNKNOWN_WINDOW);
		other.windowUnloaded(UNKNOWN_WINDOW, null);
		try {
			InvocationContext refused = reportReopened(Map.of("windowId", UNKNOWN_WINDOW));

			assertEquals(HttpServletResponse.SC_BAD_REQUEST, refused.getResponse().getStatus());
			assertFalse(other.getWindow(UNKNOWN_WINDOW).isRebuildRequested());
			assertTrue(other.getWindow(UNKNOWN_WINDOW).getUnloadedAt() != 0);
		} finally {
			other.windowClosed(UNKNOWN_WINDOW);
		}
	}

	private InvocationContext reportReopened(Map<String, Object> arguments) throws Exception {
		return postCommand(WINDOW, "", "windowReopened", arguments, false);
	}

	private InvocationContext reportDisplayClass(String window, Map<String, Object> arguments) throws Exception {
		return postCommand(window, "", "reportDisplayClass", arguments, false);
	}

	private static void assertAccepted(InvocationContext invocation) throws Exception {
		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":true}", invocation.getServletResponse().getText());
	}

	private DisplayClassModel displayModel(String window) {
		return DisplayClassModel.forSubSession(sessionContext().getSubSession(window));
	}

	/**
	 * A command that fails is answered without error status, with the message the window shows.
	 */
	public void testFailureInAnswer() throws Exception {
		displayWindow(arguments -> {
			throw new TopLogicException(ResKey.text("Storage is full."));
		});

		InvocationContext invocation = postCommand(Map.of());

		assertEquals(HttpServletResponse.SC_OK, invocation.getResponse().getStatus());
		assertEquals("{\"success\":false,\"error\":\"Storage is full.\"}",
			invocation.getServletResponse().getText());
	}

	/**
	 * A message of a type hierarchy is written as its fields alone, without the type tag that names
	 * its type among the others.
	 */
	public void testReplyOfTypeHierarchy() {
		StateEvent event = StateEvent.create().setControlId("c1").setState("{}");

		assertEquals("{\"success\":true,\"controlId\":\"c1\",\"state\":\"{}\"}",
			ReactCommandAnswer.success(event));
	}

	/**
	 * A reply type with a property of the name of a field of the answer itself is refused.
	 */
	public void testReservedPropertyRefused() {
		ReactCommandAnswer.checkReplyType(RouteRefusal.class);
		try {
			ReactCommandAnswer.checkReplyType(ReservedReply.class);
			fail("A reply type with a property 'success' must be refused.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	/**
	 * Property names of a message type, one of which clashes with the answer itself.
	 */
	public static final class ReservedReply {
		/** The name of a property. */
		public static final String SUCCESS__PROP = ReactCommandAnswer.FIELD_SUCCESS;
	}

	/**
	 * Commands and uploads are counted by their result. The name of a command the control does not know, which the
	 * sender can choose freely, creates no metric.
	 */
	public void testMetrics() throws Exception {
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		Metrics.addRegistry(metrics);
		try {
			ReactFileChipsControl field = displayFileField(new AbstractFieldModel(List.of()));
			_client.setExceptionsThrownOnErrorStatus(false);

			assertEquals(HttpServletResponse.SC_OK, postUpload(field.getID(), "small"));
			postCommand(WINDOW, field.getID(), ReactFileChipsControl.CMD_REMOVE_CHIP, Map.of("key", "x"), false);
			postCommand(field.getID(), "chosenBySender", false);

			assertEquals(Set.of("upload", ReactFileChipsControl.CMD_REMOVE_CHIP), metrics.find(ActionMetrics.ACTIONS).timers().stream()
				.map(timer -> timer.getId().getTag(ActionMetrics.ACTION_TAG)).collect(Collectors.toSet()));
			for (String action : List.of("upload", ReactFileChipsControl.CMD_REMOVE_CHIP)) {
				Timer timer = metrics.get(ActionMetrics.ACTIONS)
					.tags(ActionMetrics.ACTION_TAG, action, ActionMetrics.CONTROL_TAG, "ReactFileChipsControl",
						OperationResult.TAG, OperationResult.SUCCESS.getTagValue())
					.timer();
				assertEquals(action, 1, timer.count());
			}
		} finally {
			Metrics.removeRegistry(metrics);
		}
	}

	/** The number of open windows follows the windows of the sessions. */
	public void testWindowMetric() throws Exception {
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		new WindowMetrics().bindTo(metrics);
		Gauge windows = metrics.get(WindowMetrics.OPEN_WINDOWS).gauge();

		double before = windows.value();
		createWindow(WINDOW);
		createWindow(OTHER_WINDOW);
		assertEquals(before + 2, windows.value());

		ThreadContextManager.inContext(sessionContext().getSubSession(OTHER_WINDOW),
			() -> ReactWindowRegistry.forSession(_session).windowClosed(OTHER_WINDOW));
		assertEquals(before + 1, windows.value());
	}

	/** Displays a field for files of at most ten bytes. */
	private ReactFileChipsControl displayFileField(FieldModel files) {
		createWindow(WINDOW);
		SSEUpdateQueue queue = ReactWindowRegistry.forSession(_session).getOrCreateQueue(WINDOW);
		ReactFileChipsControl field = new ReactFileChipsControl(
			new DefaultReactContext("", WINDOW, queue, ReactWindowRegistry.forSession(_session)), files);
		field.setMaxUploadSize(10);
		queue.setRootControl(field);
		field.attach();
		queue.registerControl(field);
		return field;
	}

	/**
	 * An upload is recorded before it is handled, with the content the handler gets as well; one the
	 * server refuses for its size is not recorded.
	 */
	public void testUploadIsRecorded() throws Exception {
		FieldModel files = new AbstractFieldModel(List.of());
		ReactFileChipsControl field = displayFileField(files);
		SSEUpdateQueue queue = ReactWindowRegistry.forSession(_session).getOrCreateQueue(WINDOW);
		queue.getRecorder().start();

		assertEquals(HttpServletResponse.SC_OK, postUpload(field.getID(), "small"));
		_client.setExceptionsThrownOnErrorStatus(false);
		assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, postUpload(field.getID(), "larger than allowed"));

		assertEquals("The upload is handled.", 1, ((List<?>) files.getValue()).size());
		List<ReactCommand> steps = queue.getRecorder().steps();
		assertEquals(1, steps.size());
		UploadArguments step = (UploadArguments) steps.get(0);
		assertEquals(ScriptingSession.forRoot(field).addressOf(field), step.getAddress());
		assertEquals(List.of("a.txt"), UploadRecording.names(step));
		assertEquals("small", new String(StreamUtilities.readStreamContents(step.getFiles().get(0).getContent()),
			StandardCharsets.UTF_8));
		assertEquals("The parts addressing the upload are no arguments.", List.of(), step.getParameters());
	}

	/** Uploads a text file to the given control and answers the status of the response. */
	private int postUpload(String controlId, String content) throws Exception {
		Map<String, String> addressing =
			Map.of(UploadParts.CONTROL_ID_PART, controlId, UploadParts.WINDOW_NAME_PART, WINDOW);
		InvocationContext invocation =
			_client.newInvocation(new PostMethodWebRequest("http://ignore/" + REACT_SERVLET + "/upload"));
		List<Part> parts = new ArrayList<>();
		addressing.forEach((name, value) -> parts.add(new TextPart(name, null, value)));
		parts.add(new TextPart(UploadSupport.FILE_PART, "a.txt", content));
		// The test container does not parse multipart bodies.
		invocation.getServlet().service(new HttpServletRequestWrapper(invocation.getRequest()) {
			@Override
			public String getParameter(String name) {
				return addressing.get(name);
			}

			@Override
			public Collection<Part> getParts() {
				return parts;
			}
		}, invocation.getResponse());
		return invocation.getResponse().getStatus();
	}

	private static void assertErrorCode(String expected, InvocationContext invocation) throws Exception {
		Map<?, ?> answer = (Map<?, ?>) JSON.fromString(invocation.getServletResponse().getText());
		assertEquals(Boolean.FALSE, answer.get(ReactCommandAnswer.FIELD_SUCCESS));
		assertEquals(expected, answer.get(ReactCommandAnswer.FIELD_ERROR_CODE));
	}

	/**
	 * The entries of the given log that report a stale window.
	 */
	private static List<LogEntry> staleReports(CollectingLogListener log) {
		return log.getLogEntries().stream()
			.filter(entry -> entry.getCaller() == ReactWindowRegistry.class)
			.toList();
	}

	private InvocationContext postCommand(Map<String, Object> arguments) throws Exception {
		return postCommand(CONTROL_ID, arguments);
	}

	private InvocationContext postCommand(String controlId, Map<String, Object> arguments) throws Exception {
		return postCommand(WINDOW, controlId, COMMAND, arguments, false);
	}

	private InvocationContext postCommand(String controlId, String command, boolean ignoreStaleUi)
			throws Exception {
		return postCommand(WINDOW, controlId, command, ignoreStaleUi);
	}

	private InvocationContext postCommand(String window, String controlId, String command, boolean ignoreStaleUi)
			throws Exception {
		return postCommand(window, controlId, command, Map.of(), ignoreStaleUi);
	}

	private InvocationContext postCommand(String window, String controlId, String command,
			Map<String, Object> arguments, boolean ignoreStaleUi) throws Exception {
		Map<String, Object> payload = new HashMap<>();
		payload.put("controlId", controlId);
		payload.put("command", command);
		if (window != null) {
			payload.put("windowName", window);
		}
		payload.put("arguments", arguments);
		if (ignoreStaleUi) {
			payload.put(ReactServlet.FIELD_IGNORE_STALE_UI, Boolean.TRUE);
		}
		String body = JSON.toString(payload);
		PostMethodWebRequest request = new PostMethodWebRequest("http://ignore/" + REACT_SERVLET + "/command",
			new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)), "application/json");
		InvocationContext invocation = _client.newInvocation(request);
		invocation.getServlet().service(invocation.getRequest(), invocation.getResponse());
		return invocation;
	}

	/**
	 * Creates the window with its subsession and model scope, as rendering its page does, and
	 * displays a control in it whose commands are answered by the given handler.
	 */
	private void displayWindow(Function<Map<String, Object>, DataObject> handler) {
		createWindow(WINDOW);
		ReactCommandTarget control = new ReactCommandTarget() {
			@Override
			public String getID() {
				return CONTROL_ID;
			}

			@Override
			public DataObject executeCommand(String commandName, Map<String, Object> arguments) {
				return handler.apply(arguments);
			}
		};
		ReactWindowRegistry.forSession(_session).getOrCreateQueue(WINDOW).registerControl(control);
	}

	/**
	 * Creates the window with its subsession and model scope, as rendering its page does, without
	 * displaying a control in it.
	 */
	private void createWindow(String window) {
		TLSessionContext sessionContext = sessionContext();
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(_session);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLContext subSession = new TLContext();
		subSession.setSessionContext(sessionContext);
		sessionContext.setIfAbsent(window, subSession);
		subSession.updateSessionRevision(kb.getHistoryManager(), ((UpdateChainView) kb.getUpdateChain()).current());
		registry.getOrCreateQueue(window).setWindowContext(window, sessionContext, registry);
		ThreadContextManager.inContext(sessionContext.getSubSession(window),
			() -> registry.getOrCreateModelScope(window));
	}

	private TLSessionContext sessionContext() {
		return SessionService.getInstance().getSession(_session);
	}

	private HttpSession login() throws Exception {
		InvocationContext invocation =
			_client.newInvocation(new PostMethodWebRequest("http://ignore/" + LOGIN_SERVLET));
		HttpSession session = ThreadContext.inSystemContext(TestCommandReply.class,
			() -> SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(),
				PersonManager.getManager().getRoot()));
		_client.getResponse(invocation);
		return session;
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestCommandReply.class),
			SessionService.Module.INSTANCE, WindowModelEventService.Module.INSTANCE, CachePolicy.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
