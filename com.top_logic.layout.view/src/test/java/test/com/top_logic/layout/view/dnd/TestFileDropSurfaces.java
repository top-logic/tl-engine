/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.dnd;

import static test.com.top_logic.layout.view.dnd.FileDrops.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.Part;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.react.control.upload.UploadRecording;
import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.element.AbstractSelectableTest;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.element.layout.scripting.TLObjectByLabelNaming.TLObjectByLabelName;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.form.values.edit.editor.AcceptedTypesChecker;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.ReactUploadButtonControl;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlaceArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.identity.ObjectIdTranslation;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DataListState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.UploadCommand;
import com.top_logic.layout.view.list.DataListControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests files dropped on a control as a whole from outside the browser: on a {@code <panel>}, a
 * {@code <window>}, a {@code <data-list>} and a {@code <button>}, for their {@code <file-drop>}s and
 * for the {@link UploadCommand}s they carry.
 */
@SuppressWarnings("javadoc")
public class TestFileDropSurfaces extends AbstractSelectableTest {

	/** Name of the channel the executability of the commands decides over. */
	private static final String ALLOWED = "allowed";

	private static final String PROBE = "<action class='" + ArgumentsProbe.class.getName() + "'/>";

	private static final String BY_NAME = "<action class='" + FileNameAction.class.getName() + "'/>";

	private static final String INPUT = "<inputs><input channel='" + ALLOWED + "'/></inputs>";

	private static final String PNG = "image/png";

	private static final String PDF = "application/pdf";

	private static final String TEXT = "text/plain";

	private static final String CLOSED = "Closed.";

	/** The scope of the last panel with a {@link ScopeProbe}. */
	private static CommandScope _scope;

	private ViewContext _surfaceContext;

	private DefaultViewChannel _allowed;

	private DefaultViewChannel _target;

	private List<String> _shown;

	private ErrorSink _sink;

	/** The number of sessions, to give the controls of each other ids. */
	private int _sessions;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		FileNameAction.CONTINUATIONS.clear();
		_shown = new ArrayList<>();
		ErrorSink sink = new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				_shown.add(render(content));
			}

			@Override
			public void showWarning(HTMLFragment content) {
				_shown.add(render(content));
			}

			@Override
			public void showInfo(HTMLFragment content) {
				_shown.add(render(content));
			}
		};
		_sink = sink;
		_allowed = new DefaultViewChannel(ALLOWED);
		_target = new DefaultViewChannel("target");
		newSession();
	}

	/** Displays the controls created from now on in the window of another session, with other ids. */
	private void newSession() {
		ErrorSink sink = _sink;
		_surfaceContext = new DefaultViewContext(new ForwardingReactContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))) {
			@Override
			public ErrorSink getErrorSink() {
				return sink;
			}
		});
		for (int n = 0, cnt = ++_sessions * 100; n < cnt; n++) {
			_surfaceContext.allocateId();
		}
		_surfaceContext.registerChannel(ALLOWED, _allowed);
		_surfaceContext.registerChannel("target", _target);
		DefaultViewChannel project = new DefaultViewChannel(PROJECT_CHANNEL);
		project.set(_project);
		_surfaceContext.registerChannel(PROJECT_CHANNEL, project);
	}

	@Override
	protected void tearDown() throws Exception {
		FileNameAction.CONTINUATIONS.clear();
		_surfaceContext = null;
		_allowed = null;
		_target = null;
		_shown = null;
		_sink = null;
		_scope = null;
		super.tearDown();
	}

	// ----- <file-drop> of a panel and of a list

	public void testPanelFileDrop() throws Exception {
		ReactControl panel = control("<panel title='P'><drops>"
			+ "<file-drop accept='.pdf' refuse-if=\"if($file != null, 'Never.')\">" + PROBE + "</file-drop>"
			+ "<file-drop accept='image/*'>" + PROBE + "</file-drop>"
			+ "</drops></panel>");

		assertEquals(2, offers(panel).size());
		assertEquals(DropMode.CONTROL.wireName(), ((Map<?, ?>) offers(panel).get(0)).get(DropSupport.FILE_DROP_MODE));
		assertAccepted(probeWhole(panel, PDF));

		dropWhole(panel, "one.pdf", "two.png");
		assertEquals(List.of("two.png"), processed());
		assertEquals(List.of("file", "paths", "target", "x", "y"), ArgumentsProbe.SEEN.get(0).names());
		assertShown("one.pdf", "Never.");
	}

	public void testListFileDrop() throws Exception {
		ReactControl list = control(list(
			"<file-drop target='row' target-as='step' target-channel='target' accept='.pdf'>" + PROBE + "</file-drop>"
				+ "<file-drop>" + PROBE + "</file-drop>", ""));
		String second = rowId(list, 1);

		assertEquals(List.of(DropMode.ONTO.wireName(), DropMode.CONTROL.wireName()),
			offers(list).stream().map(offer -> ((Map<?, ?>) offer).get(DropSupport.FILE_DROP_MODE)).toList());
		assertEquals(second, probeAt(list, second, DropZone.MIDDLE, PDF).get(DropSupport.VERDICT_MARKER_KEY));

		dropAt(list, second, DropZone.MIDDLE, "one.pdf", "two.png");
		dropWhole(list, "three.pdf");
		assertEquals(List.of("one.pdf", "two.png", "three.pdf"), processed());
		assertEquals(_second, ArgumentsProbe.SEEN.get(0).get("step"));
		assertEquals(_second, _target.get());
		assertNull(ArgumentsProbe.SEEN.get(1).get("target"));
		assertNull(ArgumentsProbe.SEEN.get(2).get("target"));
		CommandFailures.failure(() -> dropAt(list, "unknown", DropZone.MIDDLE, "four.pdf"));
	}

	/** A row that is no stored object is the target of a drop as well. */
	public void testListFileDropOnValue() throws Exception {
		ReactControl list = control("<data-list><rows>[{'id': 1}, {'id': 2}]</rows>"
			+ "<file-drop target='row' target-as='step'>" + PROBE + "</file-drop></data-list>");
		dropAt(list, rowId(list, 1), DropZone.MIDDLE, "one.pdf");
		assertEquals(List.of("one.pdf"), processed());
		Map<?, ?> step = (Map<?, ?>) ArgumentsProbe.SEEN.get(0).get("step");
		assertEquals(2, ((Number) step.get("id")).intValue());
	}

	/** Files dropped on a row are recorded with the key of the row, and drop on it in another session. */
	public void testReplayOnListRow() throws Exception {
		String config = list("<file-drop target='row' target-as='step'>" + PROBE + "</file-drop>", "");
		ReactControl recorded = control(config);
		UploadArguments step = record(recorded, rowId(recorded, 1), "one.pdf");
		String key = ((DropUploadArguments) step).getTargetKey();
		assertTrue(key, ObjectIdTranslation.parseKey(key) instanceof TLObjectByLabelName);

		newSession();
		assertNull(UploadRecording.replay(control(config), step));
		assertEquals(List.of("one.pdf"), processed());
		assertEquals(_second, ArgumentsProbe.SEEN.get(0).get("step"));
	}

	public void testListRowOnly() throws Exception {
		ReactControl list = control(list("<file-drop target='row'>" + PROBE + "</file-drop>", ""));
		assertNotOffered(probeWhole(list, PDF));
		CommandFailures.failure(() -> dropWhole(list, "one.pdf"));
		assertEquals(List.of(), processed());
	}

	// ----- <upload-command drop="true"> on each surface

	public void testCommandOnSurfaces() throws Exception {
		String command = upload("");
		ReactControl panel = control("<panel><commands>" + command + "</commands></panel>");
		ReactControl window = control("<window title='W'><commands>" + command + "</commands></window>");
		ReactControl list = control(list("", command));
		ReactControl button = control(button(command));
		assertTrue(panel instanceof ReactPanelControl);
		assertTrue(window instanceof ReactWindowControl);
		assertTrue(list instanceof DataListControl);
		assertTrue(button instanceof ReactUploadButtonControl);

		for (ReactControl surface : List.of(panel, window, list, button)) {
			ArgumentsProbe.reset();
			assertEquals(1, offers(surface).size());
			assertEquals("The surface is marked as a whole.", DropMarker.CONTROL.wireName(),
				probeWhole(surface, PDF).get(DropSupport.VERDICT_MARKER));
			dropWhole(surface, "one.pdf", "two.png");
			assertEquals(List.of("one.pdf", "two.png"), processed());
		}

		assertAccepted(probeAt(list, rowId(list, 0), DropZone.MIDDLE, PDF));
	}

	/** The buttons of a surface leave the files to it. */
	public void testButtonsOfSurfaceTakeNothing() throws Exception {
		for (String xml : List.of("<panel><commands>" + upload("") + "</commands></panel>", list("", upload("")))) {
			List<ReactUploadButtonControl> buttons = new ArrayList<>();
			collect(control(xml), buttons);
			assertEquals(1, buttons.size());
			assertNull(offers(buttons.get(0)));
		}
	}

	/** Without the property, no surface has any state about files. */
	public void testNoDrop() throws Exception {
		String command = "<upload-command name='up'>" + PROBE + "</upload-command>";
		for (String xml : List.of("<panel><commands>" + command + "</commands></panel>",
			"<window title='W'><commands>" + command + "</commands></window>", list("", command),
			button(command))) {
			ReactControl surface = control(xml);
			assertEquals(Set.of(), keysAboutDrops(surface));
			if (!(surface instanceof ReactUploadButtonControl)) {
				CommandFailures.failure(() -> dropWhole(surface, "one.pdf"));
			}
		}
		assertEquals(List.of(), processed());
	}

	private static Set<?> keysAboutDrops(ReactControl control) {
		Set<Object> result = new HashSet<>(state(control).keySet());
		result.retainAll(Set.of(DropSupport.FILE_DROPS, DropSupport.FILE_DROP_VERDICTS, DropSupport.DROP_ACCEPTS,
			DropSupport.DROP_MODES, DropSupport.DROP_ACCEPTS_ANY));
		return result;
	}

	// ----- several operations

	public void testFilesAreDistributed() throws Exception {
		ReactControl panel = control("<panel><commands>"
			+ upload("accept='image/*' as='image'") + upload("accept='.pdf,image/*' as='document'")
			+ "</commands><drops><file-drop accept='.txt' as='text'>" + PROBE + "</file-drop></drops></panel>");

		assertEquals(3, offers(panel).size());
		dropWhole(panel, "one.pdf", "two.png", "three.txt", "four.xyz");
		assertEquals(List.of("three.txt", "two.png", "one.pdf"), processed());
		assertEquals(List.of("text", "image", "document"),
			ArgumentsProbe.SEEN.stream().map(seen -> seen.defaultName()).toList());
		assertEquals(1, _shown.size());
		assertShown("four.xyz");
	}

	/** The declared drop comes first, also where a command accepts the same files. */
	public void testDeclaredFirst() throws Exception {
		ReactControl panel = control("<panel><commands>" + upload("as='command'")
			+ "</commands><drops><file-drop as='declared'>" + PROBE + "</file-drop></drops></panel>");
		dropWhole(panel, "one.pdf");
		assertEquals(1, ArgumentsProbe.SEEN.size());
		assertEquals("declared", ArgumentsProbe.SEEN.get(0).defaultName());
	}

	/** The second command waits until the first one is through with its files. */
	public void testCommandsRunInTurn() throws Exception {
		ReactControl panel = control("<panel><commands>"
			+ "<upload-command name='a' drop='true' accept='.pdf'>" + BY_NAME + PROBE + "</upload-command>"
			+ "<upload-command name='b' drop='true' accept='.png'>" + BY_NAME + PROBE + "</upload-command>"
			+ "</commands></panel>");
		dropWhole(panel, "two.png", "held.pdf");
		assertEquals(List.of(), processed());
		FileNameAction.CONTINUATIONS.get(0).abort();
		assertEquals(List.of("two.png"), processed());
	}

	public void testSingleFile() throws Exception {
		ReactControl panel =
			control("<panel><commands>" + upload("multiple='false'") + "</commands></panel>");
		assertAccepted(probeWhole(panel, PDF));
		assertEquals(Boolean.FALSE, probeWhole(panel, PDF, PDF).get(DropSupport.VERDICT_ACCEPTED));
		TopLogicException refusal = CommandFailures.failure(() -> dropWhole(panel, "one.pdf", "two.pdf"));
		assertEquals(I18NConstants.ERROR_SINGLE_FILE_EXPECTED__COUNT.fill(2), refusal.getErrorKey());
		assertEquals(List.of(), processed());
	}

	/**
	 * A row taking a single file refuses two of them, those the list takes are uploaded, and the
	 * other is refused for its type.
	 */
	public void testSingleFileRowInListForSeveral() throws Exception {
		ReactControl list = control(list("<file-drop target='row' accept='image/*' multiple='false'>" + PROBE
			+ "</file-drop>", upload("accept='image/*'")));
		String first = rowId(list, 0);

		assertAccepted(probeAt(list, first, DropZone.MIDDLE, PNG, TEXT));
		assertTypeRefused((String) probeAt(list, first, DropZone.MIDDLE, TEXT, TEXT).get(DropSupport.VERDICT_REASON));

		dropAt(list, first, DropZone.MIDDLE, "one.png", "two.txt");
		assertEquals(List.of("one.png"), processed());
		assertEquals(1, _shown.size());
		assertShown("two.txt");
		assertTypeRefused(_shown.get(0));
	}

	/** Among several declared drops, too, the refusal of the type goes before that of the number. */
	public void testSingleFileDropBesideSeveral() throws Exception {
		ReactControl panel = control("<panel><drops><file-drop accept='image/*' multiple='false'>" + PROBE
			+ "</file-drop><file-drop accept='image/*'>" + PROBE + "</file-drop></drops></panel>");
		assertTypeRefused((String) probeWhole(panel, TEXT, TEXT).get(DropSupport.VERDICT_REASON));
		dropWhole(panel, "one.png", "two.txt");
		assertEquals(List.of("one.png"), processed());
		assertEquals(1, _shown.size());
		assertTypeRefused(_shown.get(0));
	}

	/** Operations that all take a single file refuse several of them with one message. */
	public void testOnlySingleFileOperations() throws Exception {
		ReactControl list = control(list("<file-drop target='row' accept='image/*' multiple='false'>" + PROBE
			+ "</file-drop>", upload("multiple='false'")));
		TopLogicException refusal =
			CommandFailures.failure(() -> dropAt(list, rowId(list, 0), DropZone.MIDDLE, "one.png", "two.png"));
		assertEquals(I18NConstants.ERROR_SINGLE_FILE_EXPECTED__COUNT.fill(2), refusal.getErrorKey());
		assertEquals(List.of(), _shown);
		assertEquals(List.of(), processed());
	}

	private static void assertTypeRefused(String message) {
		String accepted = String.join(", ", AcceptedTypesChecker.typeNames(Set.of("image/*")));
		assertTrue(message, message.contains(accepted));
		assertFalse(message, message.contains(
			Resources.getInstance().getString(I18NConstants.ERROR_SINGLE_FILE_EXPECTED__COUNT.fill(2))));
	}

	// ----- recorded and replayed

	/** The surface offers the upload to an agent only while an operation takes files. */
	public void testUploadState() throws Exception {
		String disabled = "<upload-command name='up' drop='true'>" + INPUT + disabledRule() + PROBE + "</upload-command>";
		_allowed.set("yes");
		ReactControl panel = control("<panel><commands>" + disabled + "</commands></panel>");
		ReactControl other = control("<panel><commands>" + disabled + upload("") + "</commands></panel>");
		ReactControl list = control(list("<file-drop target='row'>" + PROBE + "</file-drop>", disabled));
		assertTrue(uploadState(panel).isExecutable());

		_allowed.set(null);
		assertFalse(uploadState(panel).isExecutable());
		assertEquals(CLOSED, Resources.getInstance().getString(uploadState(panel).getI18NReasonKey()));
		assertTrue(uploadState(other).isExecutable());
		assertTrue(uploadState(list).isExecutable());
		assertEquals("The browser still asks for the reason.", 1, offers(panel).size());
	}

	private static ExecutableState uploadState(ReactControl control) {
		return control.scriptingCommandState(UploadArguments.COMMAND_NAME);
	}

	/**
	 * Files dropped on a persistent object are recorded with its key, and drop on it in another
	 * session.
	 */
	public void testReplayOnObject() throws Exception {
		ReactTreeControl recorded = stepTree();
		UploadArguments step = recordOnStep(recorded, _second, "one.pdf");
		String key = ((DropUploadArguments) step).getTargetKey();
		assertTrue(key, ObjectIdTranslation.parseKey(key) instanceof TLObjectByLabelName);

		newSession();
		ReactTreeControl fresh = stepTree();
		assertFalse(nodeId(fresh, _second).equals(nodeId(recorded, _second)));
		assertNull(UploadRecording.replay(fresh, step));
		assertEquals(List.of("one.pdf"), processed());
		assertEquals(_second, ArgumentsProbe.SEEN.get(0).get("step"));
	}

	/** An object that shares its label with another of its type is recorded by its id. */
	public void testAmbiguousObject() throws Exception {
		rename(_second, "first");
		ReactTreeControl recorded = stepTree();
		UploadArguments step = recordOnStep(recorded, _second, "one.pdf");
		assertEquals(nodeId(recorded, _second), ((DropUploadArguments) step).getTargetKey());

		assertNull(UploadRecording.replay(recorded, step));
		assertEquals(_second, ArgumentsProbe.SEEN.get(0).get("step"));
	}

	/** A replay fails if a file is refused, naming it, and processes the other files. */
	public void testReplayOfRefusedFiles() throws Exception {
		String refused = PROBE.replace("<action", "<refuse-if>if($file == null, null, 'Never.')</refuse-if><action");
		ReactTreeControl tree = stepTree();
		UploadArguments all = recordOnStep(tree, _second, "one.pdf");
		UploadArguments partly = recordOnStep(tree, _second, "one.pdf", "two.txt", "three.pdf");
		UploadArguments several = recordOnStep(tree, _second, "one.txt", "two.txt");

		TopLogicException failure = UploadRecording.replay(stepTree("", refused), all);
		assertFailure(failure, "one.pdf", "Never.");
		assertEquals("The refusal is shown once.", 1, _shown.size());
		assertEquals(List.of(), processed());

		_shown.clear();
		failure = UploadRecording.replay(stepTree("accept='.pdf'", PROBE), partly);
		assertFailure(failure, "two.txt");
		assertEquals(1, _shown.size());
		assertEquals(List.of("one.pdf", "three.pdf"), processed());

		_shown.clear();
		ArgumentsProbe.reset();
		failure = UploadRecording.replay(stepTree("accept='.pdf'", PROBE), several);
		assertFailure(failure, "one.txt", "two.txt");
		assertEquals("One message for each file.", 2, _shown.size());

		_shown.clear();
		assertNull(UploadRecording.replay(stepTree(), several));
		assertEquals(List.of("one.txt", "two.txt"), processed());
		assertEquals(List.of(), _shown);
	}

	private static void assertFailure(TopLogicException failure, String... parts) {
		assertNotNull(failure);
		String text = CommandErrors.text(failure);
		for (String part : parts) {
			assertTrue(text, text.contains(part));
		}
	}

	private ReactTreeControl stepTree() throws Exception {
		return stepTree("", PROBE);
	}

	/** A tree of the steps of the project, files dropped on a step being processed by the given drop. */
	private ReactTreeControl stepTree(String attributes, String content) throws Exception {
		return (ReactTreeControl) control("<tree><inputs><input channel='" + PROJECT_CHANNEL + "'/></inputs>"
			+ "<root>$" + PROJECT_CHANNEL + "</root><children>if($node == $" + PROJECT_CHANNEL + ", $node.get(`"
			+ qualified(PROJECT) + "#" + STEPS + "`), [])</children>"
			+ "<file-drop target='node' target-as='step' " + attributes + ">" + content + "</file-drop></tree>");
	}

	private static String nodeId(ReactTreeControl tree, TLObject step) {
		return tree.objectIdentities().idOf(step);
	}

	private static UploadArguments recordOnStep(ReactTreeControl tree, TLObject step, String... names) {
		return record(tree, nodeId(tree, step), names);
	}

	private static UploadArguments record(ReactControl control, String targetKey, String... names) {
		List<Part> parts = new ArrayList<>();
		parts.add(new TextPart(DropPlaceArguments.TARGET_KEY, null, targetKey));
		parts.add(new TextPart(DropPlaceArguments.ZONE, null, DropZone.MIDDLE.wireName()));
		for (String name : names) {
			parts.add(new TextPart(UploadSupport.FILE_PART, name, "content"));
		}
		return UploadRecording.record(control, control, parts);
	}

	/** A question of the action chain is asked for each file, the next one waiting for its answer. */
	public void testConfirmationPerFile() throws Exception {
		ReactControl panel = control("<panel><commands><upload-command name='up' drop='true'>" + BY_NAME + PROBE
			+ "</upload-command></commands></panel>");
		dropWhole(panel, "held1.pdf", "held2.pdf");
		assertEquals(1, FileNameAction.CONTINUATIONS.size());
		assertEquals(List.of(), processed());
		FileNameAction.CONTINUATIONS.get(0).resume(null);
		assertEquals(2, FileNameAction.CONTINUATIONS.size());
		FileNameAction.CONTINUATIONS.get(1).abort();
		assertEquals(1, ArgumentsProbe.SEEN.size());
	}

	// ----- the state of the command

	public void testDisabled() throws Exception {
		for (String xml : surfaces(disabledRule() + PROBE)) {
			ArgumentsProbe.reset();
			_allowed.set("yes");
			ReactControl surface = control(xml);
			assertAccepted(probeWhole(surface, PDF));

			_allowed.set(null);
			assertRefusal(CLOSED, probeWhole(surface, PDF));
			CommandFailures.failure(() -> dropWhole(surface, "one.pdf"));
			assertEquals("Dropped after the command was disabled.", List.of(), processed());

			_allowed.set("yes");
			dropWhole(surface, "one.pdf");
			assertEquals(List.of("one.pdf"), processed());
		}
	}

	public void testHidden() throws Exception {
		for (String xml : surfaces(hiddenRule() + PROBE)) {
			ArgumentsProbe.reset();
			_allowed.set("yes");
			ReactControl surface = control(xml);
			assertEquals(1, offers(surface).size());

			_allowed.set(null);
			assertEquals(List.of(), offers(surface));
			assertNotOffered(probeWhole(surface, PDF));
			CommandFailures.failure(() -> dropWhole(surface, "one.pdf"));
			assertEquals(List.of(), processed());
		}
	}

	/** The reason of a disabled command shows only if no other operation takes the files. */
	public void testDisabledBesideOther() throws Exception {
		ReactControl panel = control("<panel><commands>"
			+ "<upload-command name='a' drop='true'>" + INPUT + disabledRule() + PROBE
			+ "</upload-command>" + upload("accept='.pdf' as='other'") + "</commands></panel>");
		assertAccepted(probeWhole(panel, PDF));
		assertRefusal(CLOSED, probeWhole(panel, TEXT));
		dropWhole(panel, "one.pdf", "two.txt");
		assertEquals("other", ArgumentsProbe.SEEN.get(0).defaultName());
		assertEquals(1, ArgumentsProbe.SEEN.size());
		assertShown("two.txt", CLOSED);
	}

	/** A command contributed to the scope belongs to the surface as long as it is there. */
	public void testContributedCommand() throws Exception {
		_scope = null;
		ReactControl panel =
			control("<panel><child class='" + ScopeProbe.class.getName() + "'/></panel>");
		CommandScope scope = _scope;
		assertTrue(scope.isDropSurface());
		assertNull(offers(panel));

		control("<panel><commands>" + upload("") + "</commands><child class='" + ScopeProbe.class.getName()
			+ "'/></panel>");
		CommandModel command = _scope.getAllCommands().get(0);
		scope.addCommand(command);
		assertEquals(1, offers(panel).size());
		dropWhole(panel, "one.pdf");
		assertEquals(List.of("one.pdf"), processed());

		scope.removeCommand(command);
		assertEquals(List.of(), offers(panel));
		CommandFailures.failure(() -> dropWhole(panel, "two.pdf"));
		assertEquals(List.of("one.pdf"), processed());
	}

	/** Beside the nodes of a tree within a panel, the files are left to the panel. */
	public void testTreeInPanel() throws Exception {
		ReactControl panel = control("<panel><commands>" + upload("") + "</commands>"
			+ "<tree root=\"'root'\" children=\"if($node == 'root', ['a', 'b'], [])\">"
			+ "<file-drop target='node' accept='.pdf'>" + PROBE + "</file-drop></tree></panel>");
		List<ReactTreeControl> trees = new ArrayList<>();
		collectOf(ReactTreeControl.class, panel, trees);
		ReactTreeControl tree = trees.get(0);
		String node = (String) ((Map<?, ?>) ((List<?>) state(tree).get(ReactTreeControl.NODES)).get(0))
			.get(ReactTreeControl.NODE_ID);

		assertNotOffered(probeWhole(tree, PNG));
		Map<?, ?> refused = probeAt(tree, node, DropZone.MIDDLE, PNG);
		assertEquals(Boolean.FALSE, refused.get(DropSupport.VERDICT_ACCEPTED));
		assertNull("The refusal is final.", refused.get(DropSupport.VERDICT_NOT_OFFERED));
		assertAccepted(probeWhole(panel, PNG));
	}

	private static List<String> surfaces(String content) {
		String command =
			"<upload-command name='up' drop='true'>" + INPUT + content + "</upload-command>";
		return List.of("<panel><commands>" + command + "</commands></panel>",
			"<window title='W'><commands>" + command + "</commands></window>", list("", command),
			button(command));
	}

	/** A button with the given command, whose action is written with its class. */
	private static String button(String command) {
		return "<button>" + command.replace("<upload-command", "<action class='" + UploadCommand.class.getName() + "'")
			.replace("</upload-command>", "</action>") + "</button>";
	}

	private static String disabledRule() {
		return "<executability><disabled-if expr=\"if($" + ALLOWED + " == null, '" + CLOSED
			+ "')\"/></executability>";
	}

	private static String hiddenRule() {
		return "<executability><visible-if expr='$" + ALLOWED + " != null'/></executability>";
	}

	private static String upload(String attributes) {
		return "<upload-command drop='true' " + attributes + ">" + PROBE + "</upload-command>";
	}

	private static String list(String drops, String commands) {
		return "<data-list><inputs><input channel='" + PROJECT_CHANNEL + "'/></inputs><rows><![CDATA["
			+ PROJECT_CHANNEL + " -> $" + PROJECT_CHANNEL + ".get(`"
			+ qualified(PROJECT) + "#" + STEPS + "`)]]></rows><commands>" + commands + "</commands>" + drops
			+ "</data-list>";
	}

	private static String rowId(ReactControl list, int index) {
		return (String) ((Map<?, ?>) ((List<?>) state(list).get(DataListState.ROWS__PROP)).get(index))
			.get(DataListState.Row.ID__PROP);
	}

	private void assertShown(String... parts) {
		assertTrue(List.of(parts) + " in " + _shown,
			_shown.stream().anyMatch(message -> List.of(parts).stream().allMatch(message::contains)));
	}

	private ReactControl control(String xml) throws Exception {
		becomeUser(_root);
		ViewElement.Config config = ViewLoader.parseConfig(
			List.of(CharacterContents.newContent("<view>" + xml + "</view>", "inline-surface.view.xml")));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(getClass());
		UIElement element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		ReactControl result = (ReactControl) element.createControl(_surfaceContext);
		result.attach();
		return result;
	}

	private static void collect(ReactControl control, List<ReactUploadButtonControl> result) {
		collectOf(ReactUploadButtonControl.class, control, result);
	}

	private static <C extends ReactControl> void collectOf(Class<C> type, ReactControl control, List<C> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collectOf(type, child, result);
		}
	}

	private static String render(HTMLFragment message) {
		TagWriter out = new TagWriter();
		try {
			message.write(new DummyDisplayContext(), out);
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
		return out.toString();
	}

	/** Content of a panel telling the scope it could contribute commands to. */
	public static class ScopeProbe implements UIElement {

		/** Configuration of a {@link ScopeProbe}. */
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(ScopeProbe.class)
			Class<? extends UIElement> getImplementationClass();
		}

		/** Creates a {@link ScopeProbe}. */
		@CalledByReflection
		public ScopeProbe(InstantiationContext context, Config config) {
			// No configuration.
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			_scope = context.getScope(CommandScope.class);
			return new ReactStackControl(context, List.of());
		}
	}

	/** The test suite. */
	public static Test suite() {
		return suiteWith(TestFileDropSurfaces.class, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, MimeTypes.Module.INSTANCE,
			CommandCliqueService.Module.INSTANCE, ModelResolver.Module.INSTANCE);
	}

}
