/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.dnd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Part;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropMarker;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlaceArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScopes;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.dnd.DropConfig;
import com.top_logic.layout.view.dnd.DropOperationConfig;
import com.top_logic.layout.view.dnd.FileDropConfig;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeDropConfig;
import com.top_logic.layout.view.element.TreeDropOperationConfig;
import com.top_logic.layout.view.element.TreeElement;
import com.top_logic.layout.view.element.TreeFileDropConfig;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.list.DataGridDropConfig;
import com.top_logic.layout.view.list.DataGridDropOperationConfig;
import com.top_logic.layout.view.list.DataGridElement;
import com.top_logic.layout.view.list.DataGridFileDropConfig;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the {@code <file-drop>} of a {@code <tree>}, a {@code <table>}, a {@code <tree-table>} and a
 * {@code <data-grid>} on the controls the elements are built as: what is announced to the client, the answers to probes,
 * and the uploads that drop files.
 */
public class TestFileDrop extends BasicTestCase {

	/** The action recording what a drop runs with. */
	private static final String PROBE = "<action class='" + ArgumentsProbe.class.getName() + "'/>";

	/** The action failing or waiting depending on the name of the file. */
	private static final String BY_NAME = "<action class='" + FileNameAction.class.getName() + "'/>";

	/** Name of the channel a drop publishes its target on. */
	private static final String TARGET = "target";

	/** Name of the channel the executability of a drop decides over. */
	private static final String ALLOWED = "allowed";

	/** The first displayed object. */
	private static final String A = "a";

	/** The second displayed object. */
	private static final String B = "b";

	private static final String PNG = "image/png";

	private static final String PDF = "application/pdf";

	private ViewContext _context;

	private ViewChannel _target;

	private ViewChannel _allowed;

	/** The messages shown to the user. */
	private List<String> _shown;

	private int _probes;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ArgumentsProbe.reset();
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
		_context = new DefaultViewContext(new ForwardingReactContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))) {
			@Override
			public ErrorSink getErrorSink() {
				return sink;
			}
		});
		_target = new DefaultViewChannel(TARGET);
		_allowed = new DefaultViewChannel(ALLOWED);
		_context.registerChannel(TARGET, _target);
		_context.registerChannel(ALLOWED, _allowed);
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_target = null;
		_allowed = null;
		_shown = null;
		ArgumentsProbe.reset();
		FileNameAction.CONTINUATIONS.clear();
		super.tearDown();
	}

	/**
	 * Both kinds of drops stand in one list in their declaration order, and the script editor offers
	 * the arguments of each.
	 */
	public void testBothTagsInOneList() throws Exception {
		List<TreeDropOperationConfig> drops = treeConfig(
			"<file-drop target='node' target-as='folder' accept='.pdf'>" + PROBE + "</file-drop>"
				+ "<drop target='node'>" + PROBE + "</drop>"
				+ "<file-drop target='ordered' as='document' multiple='false'>" + PROBE + "</file-drop>").getDrops();

		assertEquals(3, drops.size());
		assertInstanceof(drops.get(0), TreeFileDropConfig.class);
		assertInstanceof(drops.get(1), TreeDropConfig.class);
		assertInstanceof(drops.get(2), TreeFileDropConfig.class);
		assertEquals("file", drops.get(0).getAs());
		assertTrue(((FileDropConfig) drops.get(0)).isMultiple());
		assertEquals("*", ((FileDropConfig) drops.get(2)).getAccept());

		assertEquals(List.of("file", "folder", "x", "y"), names(drops.get(0)));
		assertEquals(List.of("objects", "target", "x", "y"), names(drops.get(1)));
		assertEquals(List.of("document", "parent", "before"), names(drops.get(2)));
	}

	private static List<String> names(DropOperationConfig drop) {
		assertEquals(ActionScopes.scopeAt(drop).names(), ActionScopes.scopeAt(drop.getActions().get(0)).names());
		return ActionScopes.scopeAt(drop).names();
	}

	/**
	 * A {@code <drop>} accepting every drag gets no files, and announces nothing about files.
	 */
	public void testDropGetsNoFiles() throws Exception {
		ReactControl tree = tree("<drop target='node'>" + PROBE + "</drop>");

		assertEquals(List.of(), state(tree).get(DropSupport.FILE_DROPS));
		assertFalse(state(tree).containsKey(UploadSupport.MAX_UPLOAD_SIZE));
		assertNotOffered(probe(tree, A, PNG));
		assertRefused(tree, A, "a.png");
	}

	/**
	 * A {@code <file-drop>} announces neither kinds nor modes for dragged objects and gets none.
	 */
	public void testFileDropGetsNoObjects() throws Exception {
		ReactControl tree = tree("<file-drop target='node' accept='*.pdf, image/*'>" + PROBE + "</file-drop>");
		Map<?, ?> state = state(tree);

		assertEquals(Boolean.FALSE, state.get(DropSupport.DROP_ACCEPTS_ANY));
		assertEquals(List.of(), state.get(DropSupport.DROP_ACCEPTS));
		assertEquals(List.of(), state.get(DropSupport.DROP_MODES));
		assertTrue(state.containsKey(UploadSupport.MAX_UPLOAD_SIZE));
		Map<?, ?> offer = (Map<?, ?>) ((List<?>) state.get(DropSupport.FILE_DROPS)).get(0);
		assertEquals(DropMode.ONTO.wireName(), offer.get(DropSupport.FILE_DROP_MODE));
		assertEquals("image/*,.pdf", offer.get(DropSupport.FILE_DROP_ACCEPT));
		assertEquals(Boolean.TRUE, offer.get(DropSupport.FILE_DROP_MULTIPLE));

		Map<String, Object> arguments = new HashMap<>();
		arguments.put(DropArguments.SOURCE, tree.getID());
		arguments.put(DropArguments.KEYS, List.of(key(tree, A)));
		arguments.put(DropPlaceArguments.TARGET_KEY, key(tree, B));
		arguments.put(DropPlaceArguments.ZONE, DropZone.MIDDLE.wireName());
		CommandFailures.failure(() -> tree.executeClientCommand(DropSupport.CMD_DROP, arguments));
		assertEquals(List.of(), ArgumentsProbe.SEEN);
	}

	/**
	 * The actions of a drop onto a node run once per file with the target as argument and on its
	 * channel.
	 */
	public void testDropOntoNode() throws Exception {
		ReactControl tree = tree("<file-drop target='node' target-as='folder' target-channel='" + TARGET + "'>"
			+ PROBE + "</file-drop>");

		drop(tree, B, DropZone.UPPER, "one.pdf", "two.png");

		assertEquals(List.of("one.pdf", "two.png"), processed());
		ActionArguments seen = ArgumentsProbe.SEEN.get(1);
		assertEquals(List.of("file", "folder", "x", "y"), seen.names());
		assertEquals(B, seen.get("folder"));
		assertEquals(B, _target.get());
		assertEquals(List.of(), _shown);
	}

	/** The point of a drop reaches the actions from the text parts of the upload. */
	public void testPoint() throws Exception {
		ReactControl tree = tree("<file-drop target='tree'>" + PROBE + "</file-drop>");
		((UploadHandler) tree).handleUpload(new DummyDisplayContext(), List.of(
			new TextPart(DropPlaceArguments.X, null, "4.5"), new TextPart(DropPlaceArguments.Y, null, "6"),
			new TextPart(UploadSupport.FILE_PART, "one.pdf", "content")));

		assertEquals(Double.valueOf(4.5), ArgumentsProbe.SEEN.get(0).get("x"));
		assertEquals(Double.valueOf(6), ArgumentsProbe.SEEN.get(0).get("y"));
	}

	/** An insertion gets the parent and the node to insert before. */
	public void testOrderedDrop() throws Exception {
		ReactControl tree = tree("<file-drop target='ordered'>" + PROBE + "</file-drop>");

		Map<?, ?> verdict = probe(tree, B, DropZone.UPPER, PNG);
		assertEquals(DropMarker.BEFORE.wireName(), verdict.get(DropSupport.VERDICT_MARKER));
		assertEquals(key(tree, B), verdict.get(DropSupport.VERDICT_MARKER_KEY));

		drop(tree, B, DropZone.UPPER, "one.pdf");
		assertEquals("root", ArgumentsProbe.SEEN.get(0).get("parent"));
		assertEquals(B, ArgumentsProbe.SEEN.get(0).get("before"));
	}

	/**
	 * The refusal function gets no file while the files are dragged, and each file once they are
	 * dropped; a refused file is reported by its name and the reason.
	 */
	public void testRefuseIf() throws Exception {
		ReactControl tree = tree("<file-drop target='node' refuse-if=\"if($target == 'b', 'No files in b.')\">"
			+ PROBE + "</file-drop>");

		assertEquals(Boolean.TRUE, probe(tree, A, PNG).get(DropSupport.VERDICT_ACCEPTED));
		Map<?, ?> refused = probe(tree, B, PNG);
		assertEquals(Boolean.FALSE, refused.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals("No files in b.", refused.get(DropSupport.VERDICT_REASON));
		assertFalse("A refusal is final.", refused.containsKey(DropSupport.VERDICT_NOT_OFFERED));

		drop(tree, B, DropZone.MIDDLE, "one.pdf", "two.pdf");
		assertEquals(List.of(), processed());
		assertShown("one.pdf", "No files in b.");
		assertShown("two.pdf", "No files in b.");
		assertEquals(2, _shown.size());

		drop(tree, A, DropZone.MIDDLE, "one.pdf");
		assertEquals(List.of("one.pdf"), processed());
	}

	/** The refusal function sees that a file is given only after the drop. */
	public void testRefuseIfGetsFile() throws Exception {
		ReactControl tree =
			tree("<file-drop target='node' refuse-if='$file != null'>" + PROBE + "</file-drop>");

		assertEquals(Boolean.TRUE, probe(tree, A, PNG).get(DropSupport.VERDICT_ACCEPTED));
		drop(tree, A, DropZone.MIDDLE, "one.pdf");
		assertEquals(List.of(), processed());
		assertEquals(1, _shown.size());
	}

	/** The target rules refuse files, dragged as well as dropped. */
	public void testTargetExecutability() throws Exception {
		ReactControl tree = tree("<file-drop target='node'>"
			+ "<target-executability><disabled-if expr=\"if($target == 'b', 'Locked.')\"/></target-executability>"
			+ PROBE + "</file-drop>");

		assertEquals("Locked.", probe(tree, B, PNG).get(DropSupport.VERDICT_REASON));
		drop(tree, B, DropZone.MIDDLE, "one.pdf");
		assertShown("one.pdf", "Locked.");
		assertEquals(List.of(), processed());
	}

	/** Refused and failing files are reported, the others are processed. */
	public void testMixedFiles() throws Exception {
		ReactControl tree =
			tree("<file-drop target='node' accept='.pdf'>" + BY_NAME + PROBE + "</file-drop>");

		drop(tree, A, DropZone.MIDDLE, "one.pdf", "notes.xyz", "broken.pdf", "two.pdf");
		assertEquals(List.of("one.pdf", "two.pdf"), processed());
		assertEquals(2, _shown.size());
		assertTrue(_shown.get(0), _shown.get(0).contains("notes.xyz"));
		assertShown("broken.pdf", FileNameAction.REASON);
	}

	/**
	 * The next file waits for a chain an action holds, and is processed also when the chain is
	 * aborted or fails after it was continued.
	 */
	public void testNextFileWaits() throws Exception {
		ReactControl tree = tree("<file-drop target='node' target-channel='" + TARGET + "'>" + BY_NAME + PROBE
			+ "</file-drop>");

		drop(tree, A, DropZone.MIDDLE, "held1.pdf", "held2.pdf", "last.pdf");
		assertEquals("The first file waits.", 1, FileNameAction.CONTINUATIONS.size());
		assertEquals(List.of(), processed());

		_target.set(null);
		FileNameAction.CONTINUATIONS.get(0).resume("ignored");
		assertEquals(List.of("held1.pdf"), processed());
		assertEquals("The second file waits.", 2, FileNameAction.CONTINUATIONS.size());
		assertEquals("The channel is written for each file.", A, _target.get());

		FileNameAction.CONTINUATIONS.get(1).abort();
		assertEquals(List.of("held1.pdf", "last.pdf"), processed());
		assertEquals(List.of(), _shown);
	}

	/** A chain failing after a user's answer is reported by the name of the file, and the rest goes on. */
	public void testFailureAfterHold() throws Exception {
		ReactControl tree = tree("<file-drop target='node'>" + BY_NAME
			+ "<execute-script function='throw(\"Late.\")'/>" + "</file-drop>");

		drop(tree, A, DropZone.MIDDLE, "held1.pdf", "held2.pdf");
		FileNameAction.CONTINUATIONS.get(0).resume(null);
		assertShown("held1.pdf", "Late.");
		assertEquals("The second file is processed.", 2, FileNameAction.CONTINUATIONS.size());
	}

	/** Many files are processed without exhausting the stack. */
	public void testManyFiles() throws Exception {
		ReactControl tree = tree("<file-drop target='node'>" + PROBE + "</file-drop>");
		String[] names = new String[5000];
		for (int n = 0; n < names.length; n++) {
			names[n] = n + ".pdf";
		}
		drop(tree, A, DropZone.MIDDLE, names);
		assertEquals(List.of(names), processed());
	}

	/** A drop for a single file refuses several files with one message. */
	public void testSingleFile() throws Exception {
		ReactControl tree = tree("<file-drop target='node' multiple='false'>" + PROBE + "</file-drop>");

		assertEquals(Boolean.TRUE, probe(tree, A, PNG).get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(Boolean.FALSE, probe(tree, A, PNG, PDF).get(DropSupport.VERDICT_ACCEPTED));

		TopLogicException refusal =
			CommandFailures.failure(() -> drop(tree, A, DropZone.MIDDLE, "one.pdf", "two.pdf"));
		assertEquals(I18NConstants.ERROR_SINGLE_FILE_EXPECTED__COUNT.fill(2), refusal.getErrorKey());
		assertEquals(List.of(), processed());
		assertEquals(List.of(), _shown);

		drop(tree, A, DropZone.MIDDLE, "one.pdf");
		assertEquals(List.of("one.pdf"), processed());
	}

	/** Each file goes to the first drop accepting it. */
	public void testFilesAreDistributed() throws Exception {
		ReactControl tree = tree(
			"<file-drop target='node' accept='image/*' as='image'>" + PROBE + "</file-drop>"
				+ "<file-drop target='node' accept='.pdf' as='document'>" + PROBE + "</file-drop>");

		drop(tree, A, DropZone.MIDDLE, "one.pdf", "two.png", "three.xyz");
		assertEquals(List.of("one.pdf", "two.png"), processed());
		assertEquals("document", ArgumentsProbe.SEEN.get(0).defaultName());
		assertEquals("image", ArgumentsProbe.SEEN.get(1).defaultName());
		assertEquals(1, _shown.size());
		assertTrue(_shown.get(0), _shown.get(0).contains("three.xyz"));
	}

	/** A disabled drop is as if not declared, and is announced as soon as it is enabled. */
	public void testDisabledDrop() throws Exception {
		ReactControl tree = tree("<file-drop target='node' input='" + ALLOWED + "'>"
			+ "<executability><disabled-if expr='$" + ALLOWED + " == null'/></executability>"
			+ PROBE + "</file-drop>");

		assertEquals(List.of(), state(tree).get(DropSupport.FILE_DROPS));
		assertNotOffered(probe(tree, A, PNG));
		assertRefused(tree, A, "one.pdf");

		_allowed.set("yes");
		assertEquals(1, ((List<?>) state(tree).get(DropSupport.FILE_DROPS)).size());
		assertEquals(Boolean.TRUE, probe(tree, A, PNG).get(DropSupport.VERDICT_ACCEPTED));
		drop(tree, A, DropZone.MIDDLE, "one.pdf");
		assertEquals("yes", ArgumentsProbe.SEEN.get(0).get(ALLOWED));
	}

	/** Beside the nodes, a drop onto a node is not offered. */
	public void testBesideNodes() throws Exception {
		ReactControl tree = tree("<file-drop target='node'>" + PROBE + "</file-drop>");
		assertNotOffered(probe(tree, null, PNG));
		assertRefused(tree, null, "one.pdf");
	}

	/** A probe refuses only files that cannot be of an accepted type. */
	public void testProbeTypes() throws Exception {
		ReactControl tree = tree("<file-drop target='node' accept='image/*,.pdf'>" + PROBE + "</file-drop>");

		Map<?, ?> accepted = probe(tree, A, PNG);
		assertEquals(Boolean.TRUE, accepted.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(DropMarker.INTO.wireName(), accepted.get(DropSupport.VERDICT_MARKER));
		assertEquals(key(tree, A), accepted.get(DropSupport.VERDICT_MARKER_KEY));
		assertEquals(Boolean.TRUE, probe(tree, A, PDF).get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(Boolean.TRUE, probe(tree, A, "").get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(Boolean.TRUE, probe(tree, A, "text/plain", PNG).get(DropSupport.VERDICT_ACCEPTED));

		Map<?, ?> refused = probe(tree, A, "text/plain", "text/html");
		assertEquals(Boolean.FALSE, refused.get(DropSupport.VERDICT_ACCEPTED));
		assertNotNull(refused.get(DropSupport.VERDICT_REASON));
	}

	/** A name for a reference the drop does not have and duplicate names are configuration errors. */
	public void testNamingErrors() throws Exception {
		assertError("<file-drop target='ordered' target-as='folder'>" + PROBE + "</file-drop>",
			"A <" + FileDropConfig.TAG_NAME + ">", "'" + DropOperationConfig.TARGET_AS + "'");
		assertError("<file-drop target='node' target-as='file'>" + PROBE + "</file-drop>",
			"A <" + FileDropConfig.TAG_NAME + ">", "the name 'file'");
		assertError("<drop target='node' target-as='objects'>" + PROBE + "</drop>",
			"A <" + DropConfig.TAG_NAME + ">", "the name 'objects'");
	}

	private static void assertError(String drop, String... parts) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		new DefaultInstantiationContext(log).getInstance(treeConfig(drop));
		assertEquals(1, log.getErrors().size());
		for (String part : parts) {
			assertTrue(log.getErrors().get(0), log.getErrors().get(0).contains(part));
		}
	}

	/** Files are dropped onto and between the rows of a table. */
	public void testTable() throws Exception {
		ReactControl table = control("table", TableElement.Config.class, "<table>"
			+ "<file-drop target='row' accept='.pdf'>" + PROBE + "</file-drop>"
			+ "<file-drop target='ordered'>" + PROBE + "</file-drop>"
			+ "<drop target='row'>" + PROBE + "</drop>"
			+ COLUMNS + "<rows>['a', 'b']</rows></table>");

		assertEquals(2, ((List<?>) state(table).get(DropSupport.FILE_DROPS)).size());
		assertEquals(List.of(DropMode.ONTO.wireName()), state(table).get(DropSupport.DROP_MODES));
		assertEquals(Boolean.TRUE, probe(table, B, PDF).get(DropSupport.VERDICT_ACCEPTED));

		drop(table, B, DropZone.UPPER, "one.pdf", "two.png");
		assertEquals(List.of("file", "target", "x", "y"), ArgumentsProbe.SEEN.get(0).names());
		assertEquals(B, ArgumentsProbe.SEEN.get(0).get("target"));
		assertEquals(List.of("file", "before"), ArgumentsProbe.SEEN.get(1).names());
		assertEquals(B, ArgumentsProbe.SEEN.get(1).get("before"));
	}

	/** Files are dropped under the rows of a tree table. */
	public void testTreeTable() throws Exception {
		ReactControl table = control("tree-table", TreeTableElement.Config.class,
			"<tree-table root=\"'root'\" children=\"if($node == 'root', ['a', 'b'], [])\">"
				+ "<file-drop target='ordered' parent-as='folder'>" + PROBE + "</file-drop>"
				+ COLUMNS + "</tree-table>");

		drop(table, B, DropZone.MIDDLE, "one.pdf");
		assertEquals(List.of("file", "folder", "before"), ArgumentsProbe.SEEN.get(0).names());
		assertEquals(B, ArgumentsProbe.SEEN.get(0).get("folder"));
	}

	/** Both kinds of drops stand in the list of a data grid, each with the arguments of a cell. */
	public void testDataGridDrops() throws Exception {
		List<DataGridDropOperationConfig> drops = read("data-grid", DataGridElement.Config.class, gridXml("",
			"<drop column-as='lane'>" + PROBE + "</drop><file-drop row-as='line'>" + PROBE + "</file-drop>")).getDrops();

		assertInstanceof(drops.get(0), DataGridDropConfig.class);
		assertInstanceof(drops.get(1), DataGridFileDropConfig.class);
		assertEquals(List.of("objects", "lane", "row", "x", "y"), names(drops.get(0)));
		assertEquals(List.of("file", "column", "line", "x", "y"), names(drops.get(1)));
	}

	/**
	 * Files are dropped on a column of a data grid without rows, also where the drop names a card of
	 * it.
	 */
	public void testDataGrid() throws Exception {
		ReactControl grid = grid("", "<file-drop accept='.pdf' column-channel='" + TARGET + "' "
			+ "refuse-if=\"if($column == 'b', 'No files in b.')\">" + PROBE + "</file-drop>");
		String column = (String) columnState(grid, 0).get(ReactDataGridControl.COLUMN_KEY);

		assertEquals(1, ((List<?>) state(grid).get(DropSupport.FILE_DROPS)).size());
		assertTrue(state(grid).containsKey(UploadSupport.MAX_UPLOAD_SIZE));
		assertEquals(List.of(), state(grid).get(DropSupport.DROP_ACCEPTS));
		assertEquals(Boolean.FALSE, state(grid).get(DropSupport.DROP_ACCEPTS_ANY));

		for (String key : List.of(column, cardKey(grid, 0))) {
			Map<?, ?> verdict = probeAt(grid, key, DropZone.MIDDLE, PDF);
			assertEquals(DropMarker.INTO.wireName(), verdict.get(DropSupport.VERDICT_MARKER));
			assertEquals("The cell is marked.", column, verdict.get(DropSupport.VERDICT_MARKER_KEY));
		}
		Map<?, ?> refused =
			probeAt(grid, (String) columnState(grid, 1).get(ReactDataGridControl.COLUMN_KEY), DropZone.MIDDLE, PDF);
		assertEquals("No files in b.", refused.get(DropSupport.VERDICT_REASON));
		assertNotOffered(probeAt(grid, null, DropZone.NONE, PDF));

		dropAt(grid, column, DropZone.MIDDLE, "one.pdf", "two.xyz");
		dropAt(grid, cardKey(grid, 0), DropZone.MIDDLE, "three.pdf");
		assertEquals(List.of("one.pdf", "three.pdf"), processed());
		for (ActionArguments seen : ArgumentsProbe.SEEN) {
			assertEquals(A, seen.get("column"));
			assertNull(seen.get("row"));
		}
		assertEquals(A, _target.get());
		assertEquals(1, _shown.size());

		dropAt(grid, cardKey(grid, 1), DropZone.MIDDLE, "four.pdf");
		assertShown("four.pdf", "No files in b.");
		CommandFailures.failure(() -> dropAt(grid, "unknown", DropZone.MIDDLE, "five.pdf"));
		assertEquals(2, processed().size());
	}

	/** Files dropped on a cell of a data grid with rows refer to its column and its row. */
	public void testDataGridWithRows() throws Exception {
		ReactControl grid = grid("rows=\"['r', 's']\" row=\"if($element == 'a', 'r', 's')\"",
			"<file-drop>" + PROBE + "</file-drop>");
		Map<?, ?> row = (Map<?, ?>) ((List<?>) state(grid).get(ReactDataGridControl.ROWS)).get(1);
		Map<?, ?> cell = (Map<?, ?>) ((List<?>) row.get(ReactDataGridControl.ROW_CELLS)).get(0);

		dropAt(grid, (String) cell.get(ReactDataGridControl.CELL_KEY), DropZone.MIDDLE, "one.pdf");
		assertEquals(A, ArgumentsProbe.SEEN.get(0).get("column"));
		assertEquals("s", ArgumentsProbe.SEEN.get(0).get("row"));
	}

	/** A data grid with a drop of objects only takes no files, and the drop is applied as before. */
	public void testDataGridObjects() throws Exception {
		ReactControl grid = grid("", "<drag kind='card'/><drop accept='card'>" + PROBE + "</drop>");
		String target = (String) columnState(grid, 1).get(ReactDataGridControl.COLUMN_KEY);

		assertEquals(List.of(), state(grid).get(DropSupport.FILE_DROPS));
		assertNotOffered(probeAt(grid, target, DropZone.MIDDLE, PDF));
		CommandFailures.failure(() -> dropAt(grid, target, DropZone.MIDDLE, "one.pdf"));
		assertEquals(List.of(), ArgumentsProbe.SEEN);

		Map<String, Object> arguments = new HashMap<>();
		arguments.put(DropArguments.SOURCE, grid.getID());
		arguments.put(DropArguments.KEYS, List.of(cardKey(grid, 0)));
		arguments.put(DropPlaceArguments.TARGET_KEY, target);
		arguments.put(DropPlaceArguments.ZONE, DropZone.NONE.wireName());
		grid.executeClientCommand(DropSupport.CMD_DROP, arguments);
		assertEquals(List.of(A), ArgumentsProbe.SEEN.get(0).value());
		assertEquals(B, ArgumentsProbe.SEEN.get(0).get("column"));
	}

	/** A displayed data grid of the columns and cards {@link #A} and {@link #B} with the given drops. */
	private ReactControl grid(String attributes, String drops) throws ConfigurationException {
		return control("data-grid", DataGridElement.Config.class, gridXml(attributes, drops));
	}

	private static String gridXml(String attributes, String drops) {
		return "<data-grid columns=\"['a', 'b']\" items=\"['a', 'b']\" column=\"$element\" " + attributes + "><card><text input='element'/></card>" + drops
			+ "</data-grid>";
	}

	private static Map<?, ?> columnState(ReactControl grid, int index) {
		return (Map<?, ?>) ((List<?>) state(grid).get(ReactDataGridControl.COLUMNS)).get(index);
	}

	/** The client-side key of the only card of the given column of a grid without rows. */
	private static String cardKey(ReactControl grid, int column) {
		Map<?, ?> card = (Map<?, ?>) ((List<?>) columnState(grid, column).get(ReactDataGridControl.COLUMN_CARDS)).get(0);
		return (String) card.get(ReactDataGridControl.CARD_KEY);
	}

	private static final String COLUMNS = "<columns><computed-column name='value' type='tl.core:String'>"
		+ "<value>$row</value></computed-column></columns>";

	private void assertShown(String... parts) {
		assertTrue(List.of(parts) + " in " + _shown,
			_shown.stream().anyMatch(message -> List.of(parts).stream().allMatch(message::contains)));
	}

	private static void assertNotOffered(Map<?, ?> verdict) {
		assertEquals(Boolean.FALSE, verdict.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(Boolean.TRUE, verdict.get(DropSupport.VERDICT_NOT_OFFERED));
	}

	private void assertRefused(ReactControl control, String target, String file) {
		CommandFailures.failure(() -> drop(control, target, DropZone.MIDDLE, file));
		assertEquals(List.of(), processed());
	}

	/** The names of the files the recording action was run with. */
	private static List<String> processed() {
		return ArgumentsProbe.SEEN.stream().map(arguments -> ((BinaryData) arguments.value()).getName()).toList();
	}

	private Map<?, ?> probe(ReactControl control, String target, String... types) {
		return probe(control, target, DropZone.MIDDLE, types);
	}

	/** The verdict on files of the given types hovering the given object. */
	private Map<?, ?> probe(ReactControl control, String target, DropZone zone, String... types) {
		return probeAt(control, target == null ? null : key(control, target), target == null ? DropZone.NONE : zone,
			types);
	}

	/** The verdict on files of the given types hovering the item with the given client-side key. */
	private Map<?, ?> probeAt(ReactControl control, String key, DropZone zone, String... types) {
		String id = "p" + _probes++;
		Map<String, Object> arguments = new HashMap<>();
		if (key != null) {
			arguments.put(DropPlaceArguments.TARGET_KEY, key);
		}
		arguments.put(DropPlaceArguments.ZONE, zone.wireName());
		arguments.put(FileDropProbeArguments.DRAG, "drag");
		arguments.put(FileDropProbeArguments.PROBE, id);
		arguments.put(FileDropProbeArguments.TYPES, List.of(types));
		control.executeClientCommand(DropSupport.CMD_FILE_DROP_PROBE, arguments);
		Map<?, ?> verdicts = (Map<?, ?>) state(control).get(DropSupport.FILE_DROP_VERDICTS);
		assertEquals("The verdicts of a drag accumulate.", _probes, verdicts.size());
		return (Map<?, ?>) verdicts.get(id);
	}

	/** Drops files of the given names on the given object, {@code null} for a drop beside them. */
	private static void drop(ReactControl control, String target, DropZone zone, String... names) {
		dropAt(control, target == null ? null : key(control, target), target == null ? DropZone.NONE : zone, names);
	}

	/** Drops files of the given names on the item with the given client-side key. */
	private static void dropAt(ReactControl control, String key, DropZone zone, String... names) {
		List<Part> parts = new ArrayList<>();
		if (key != null) {
			parts.add(new TextPart(DropPlaceArguments.TARGET_KEY, null, key));
		}
		parts.add(new TextPart(DropPlaceArguments.ZONE, null, zone.wireName()));
		for (String name : names) {
			parts.add(new TextPart(UploadSupport.FILE_PART, name, "content"));
		}
		((UploadHandler) control).handleUpload(new DummyDisplayContext(), parts);
	}

	/** The client-side key of the given one of the displayed objects {@link #A} and {@link #B}. */
	private static String key(ReactControl control, String object) {
		int index = List.of(A, B).indexOf(object);
		if (control instanceof TableViewControl<?> table) {
			return table.rowIdAt(index);
		}
		List<?> nodes = (List<?>) state(control).get(ReactTreeControl.NODES);
		return (String) ((Map<?, ?>) nodes.get(index)).get(ReactTreeControl.NODE_ID);
	}

	/** A displayed tree of the nodes {@link #A} and {@link #B} with the given drops. */
	private ReactControl tree(String drops) throws ConfigurationException {
		return control("tree", TreeElement.Config.class, treeXml(drops));
	}

	private static String treeXml(String drops) {
		return "<tree root=\"'root'\" children=\"if($node == 'root', ['a', 'b'], [])\">" + drops + "</tree>";
	}

	private static TreeElement.Config treeConfig(String drops) throws ConfigurationException {
		return read("tree", TreeElement.Config.class, treeXml(drops));
	}

	private ReactControl control(String tag, Class<? extends UIElement.Config> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFileDrop.class);
		UIElement element = context.getInstance(read(tag, type, xml));
		context.checkErrors();
		ReactControl control = (ReactControl) element.createControl(_context);
		control.attach();
		return control;
	}

	private static <C extends UIElement.Config> C read(String tag, Class<C> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFileDrop.class);
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml, "test-file-drop.view.xml"));
		C result = type.cast(reader.read());
		context.checkErrors();
		return result;
	}

	private static Map<?, ?> state(ReactControl control) {
		String json = control.stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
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

	/**
	 * The suite of tests.
	 *
	 * @implNote The items and rules are TL-Script expressions, the accepted types need the
	 *           {@link MimeTypes}, the tables the services building their columns.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFileDrop.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				MimeTypes.Module.INSTANCE, ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
