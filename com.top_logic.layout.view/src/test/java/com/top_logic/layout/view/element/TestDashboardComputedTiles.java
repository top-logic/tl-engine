/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.layout.ActivateTileArguments;
import com.top_logic.layout.react.control.layout.HideTileArguments;
import com.top_logic.layout.react.control.layout.ItemAction;
import com.top_logic.layout.react.control.layout.ReactDashboardControl;
import com.top_logic.layout.react.control.layout.TileWidth;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliques;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.DisabledIf;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLModule;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests the tiles a {@link TileListElement &lt;tiles&gt;} entry contributes to a
 * {@link DashboardElement dashboard}: one tile per object, between the fixed tiles, sized by the
 * scripts over the object, following the computed objects, and named and activated with the object.
 */
public class TestDashboardComputedTiles extends BasicTestCase {

	/** Name of the view given inline. */
	private static final String INLINE_VIEW = "inline-dashboard-computed-tiles.view.xml";

	/** Id of the dashboard. */
	private static final String DASHBOARD = "computed";

	/** Name of the channel holding the objects the tiles are computed from. */
	private static final String NAMES = "names";

	/** Id of the {@code <tiles>} entry. */
	private static final String OBJECTS = "objects";

	/** Id of the fixed tile before the {@code <tiles>} entry. */
	private static final String FIRST = "first";

	/** Id of the fixed tile behind the {@code <tiles>} entry. */
	private static final String LAST = "last";

	/** The name the object is given by {@link TileListElement.Config#ELEMENT_AS}. */
	private static final String ELEMENT_AS = "name";

	/** The script computing the name of a tile from its object. */
	private static final String TILE_NAME_SCRIPT = "toString(\"Tile \", $" + ELEMENT_AS + ")";

	/** The object whose tile is wide and two rows high. */
	private static final String BIG = "b";

	/** The object the action is disabled for. */
	private static final String LOCKED = "locked";

	/** The reason the action is disabled for {@link #LOCKED}. */
	private static final String LOCKED_REASON = "The object is locked.";

	/** The personal configuration key holding the tile order of the dashboard. */
	private static final String ORDER_KEY = "dashboard.tileOrder." + DASHBOARD;

	/** State key holding the descriptors of the shown tiles. */
	private static final String CHILDREN = "children";

	/** Descriptor key holding a tile's id. */
	private static final String TILE_ID = "id";

	/** Descriptor key holding a tile's width. */
	private static final String TILE_WIDTH = "width";

	/** Descriptor key holding a tile's row span. */
	private static final String TILE_ROW_SPAN = "rowSpan";

	/** Descriptor key holding a tile's name. */
	private static final String TILE_LABEL = "label";

	/** Descriptor key holding the control of a tile. */
	private static final String TILE_CONTROL = "control";

	/** Descriptor key holding the action of a tile. */
	private static final String TILE_ACTION = "action";

	private ViewContext _context;

	private ViewChannel _names;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		ArgumentsProbe.reset();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_names = new DefaultViewChannel(NAMES);
		_context.registerChannel(NAMES, _names);
		_names.set(List.of("a", BIG));
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_context = null;
		_names = null;

		super.tearDown();
	}

	/**
	 * The computed tiles stand at the place of their entry, in the order of the objects, with the
	 * ids, widths, row spans and names the scripts compute.
	 */
	public void testMixedOrderAndSizes() throws Exception {
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();

		assertEquals(List.of(FIRST, tileId("a"), tileId(BIG), LAST), tileIds(dashboard));

		Map<?, ?> a = tile(dashboard, tileId("a"));
		assertEquals(TileWidth.QUARTER.getExternalName(), a.get(TILE_WIDTH));
		assertEquals(1, ((Number) a.get(TILE_ROW_SPAN)).intValue());
		assertEquals("Tile a", a.get(TILE_LABEL));

		Map<?, ?> big = tile(dashboard, tileId(BIG));
		assertEquals(TileWidth.FULL.getExternalName(), big.get(TILE_WIDTH));
		assertEquals(2, ((Number) big.get(TILE_ROW_SPAN)).intValue());
	}

	/**
	 * A new object gets a tile, the tile of a vanished object disappears, and the tile of an object
	 * that stays keeps its control.
	 */
	public void testTilesFollowTheObjects() throws Exception {
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();
		Object bigControl = controlId(dashboard, tileId(BIG));

		_names.set(List.of(BIG, "c"));

		assertEquals(List.of(FIRST, tileId(BIG), tileId("c"), LAST), tileIds(dashboard));
		assertEquals("The tile of an object that stays keeps its control.", bigControl,
			controlId(dashboard, tileId(BIG)));
	}

	/**
	 * Equal objects have a tile each, the further ones numbered in their ids, and each tile keeps its
	 * control and is opened with its object.
	 */
	public void testEqualObjects() throws Exception {
		_names.set(List.of("a", BIG, "a"));
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();
		assertEquals(List.of(FIRST, tileId("a"), tileId(BIG), tileId("a#2"), LAST), tileIds(dashboard));
		Object first = controlId(dashboard, tileId("a"));
		Object second = controlId(dashboard, tileId("a#2"));
		assertFalse(first.equals(second));

		activate(dashboard, "a#2");
		assertEquals("a", ArgumentsProbe.SEEN.get(0).value());

		_names.set(List.of("a", "c", "a", "a"));
		assertEquals(List.of(FIRST, tileId("a"), tileId("c"), tileId("a#2"), tileId("a#3"), LAST), tileIds(dashboard));
		assertEquals(first, controlId(dashboard, tileId("a")));
		assertEquals(second, controlId(dashboard, tileId("a#2")));
	}

	/** Different objects of the same text have a tile each, also beside a text looking like a numbered one. */
	public void testObjectsOfTheSameText() throws Exception {
		_names.set(List.of("1", 1, "1#2", 1));
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();
		assertEquals(List.of(FIRST, tileId("1"), tileId("1#3"), tileId("1#2"), tileId("1#4"), LAST),
			tileIds(dashboard));
	}

	/**
	 * The width, the row span and the name of a tile follow an input written between building and
	 * displaying the dashboard, though the objects are the same.
	 */
	public void testInputChangedBeforeDisplay() throws Exception {
		_names.set(null);
		ReactDashboardControl dashboard = createView(_context, """
			<view>
				<dashboard id="%s">
					<tiles id="%s" inputs="%s" items='["a"]'
						label='if($%s == null, "before", "after")'
						row-span="if($%s == null, 1, 2)"
						width='if($%s == null, "quarter", "full")'
					>
						<text input="element"/>
					</tiles>
				</dashboard>
			</view>
			""".formatted(DASHBOARD, OBJECTS, NAMES, NAMES, NAMES, NAMES));
		_names.set("changed");
		dashboard.attach();

		Map<?, ?> tile = tile(dashboard, tileId("a"));
		assertEquals("after", tile.get(TILE_LABEL));
		assertEquals(2, ((Number) tile.get(TILE_ROW_SPAN)).intValue());
		assertEquals(TileWidth.FULL.getExternalName(), tile.get(TILE_WIDTH));
	}

	/**
	 * The stored order of the user comes first, stored ids without a tile are skipped, the other
	 * tiles follow in the order of their declaration, and a tile of a new object is placed behind
	 * the stored ones.
	 */
	public void testStoredOrder() throws Exception {
		inUserContext(() -> {
			PersonalConfiguration.getPersonalConfiguration().setJSONValue(ORDER_KEY,
				List.of(LAST, tileId(BIG), "gone"));

			ReactDashboardControl dashboard = createDashboard(_context);
			dashboard.attach();
			assertEquals(List.of(LAST, tileId(BIG), FIRST, tileId("a")), tileIds(dashboard));

			_names.set(List.of("a", BIG, "c"));
			assertEquals(List.of(LAST, tileId(BIG), FIRST, tileId("a"), tileId("c")), tileIds(dashboard));
		});
	}

	/**
	 * A computed tile is hidden like a fixed one, the hidden tile is offered to be added again
	 * under its name, and a command for the tile of a vanished object is withdrawn.
	 */
	public void testHideComputedTile() throws Exception {
		inUserContext(() -> {
			CommandScope scope = new CommandScope(List.of());
			ReactDashboardControl dashboard = createDashboard(_context.withScope(CommandScope.class, scope));
			dashboard.attach();
			dashboard.enterEditMode();

			assertNull(CommandFailures.outcome(() -> dashboard.executeClientCommand(
				ReactDashboardControl.HIDE_COMMAND, Map.of(HideTileArguments.TILE_ID, tileId("a")))));
			assertEquals(List.of(FIRST, tileId(BIG), LAST), tileIds(dashboard));
			assertEquals(Map.of(tileId("a"), Boolean.FALSE), PersonalConfiguration.getPersonalConfiguration()
				.getJSONValue("dashboard.tileVisibility." + DASHBOARD));

			CommandModel add = tileCommand(scope, tileId("a"));
			assertNotNull(add);
			assertTrue("The hidden tile is offered to be added.", add.isVisible());
			assertEquals("Tile a", add.getLabel());

			_names.set(List.of(BIG));
			assertNull("The command of a vanished tile is withdrawn.", tileCommand(scope, tileId("a")));
		});
	}

	/**
	 * Activating a computed tile runs the action with its object, named by
	 * {@link TileListElement.Config#ELEMENT_AS}; an object the action is disabled for shows it and
	 * activating its tile runs nothing.
	 */
	public void testActivation() throws Exception {
		_names.set(List.of("a", LOCKED));
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();

		Map<?, ?> action = (Map<?, ?>) tile(dashboard, tileId("a")).get(TILE_ACTION);
		assertEquals(Boolean.FALSE, action.get(ItemAction.DISABLED));
		Map<?, ?> locked = (Map<?, ?>) tile(dashboard, tileId(LOCKED)).get(TILE_ACTION);
		assertEquals(Boolean.TRUE, locked.get(ItemAction.DISABLED));
		assertEquals(LOCKED_REASON, locked.get(ItemAction.TOOLTIP));
		assertNull("A fixed tile without action is no entry point.", tile(dashboard, FIRST).get(TILE_ACTION));

		activate(dashboard, LOCKED);
		assertEquals("The action does not run for a refused object.", List.of(), ArgumentsProbe.SEEN);

		activate(dashboard, "a");
		assertEquals(1, ArgumentsProbe.SEEN.size());
		assertEquals("a", ArgumentsProbe.SEEN.get(0).value());
		assertEquals("a", ArgumentsProbe.SEEN.get(0).get(ELEMENT_AS));
	}

	/**
	 * A computed tile is opened under the name the label script computes, the name it is moved
	 * under.
	 */
	public void testActionNamedByLabelScript() throws Exception {
		ReactDashboardControl dashboard = createDashboard(_context);
		dashboard.attach();

		assertNamed(dashboard, tileId("a"), "Tile a");
	}

	/**
	 * Without a label script, and where the script yields nothing - no value, or an empty text - the
	 * tile is named by the label of its object.
	 */
	public void testNamedByObject() throws Exception {
		ReactDashboardControl withoutScript = createDashboard(_context, "", "");
		withoutScript.attach();
		assertNamed(withoutScript, tileId("a"), "a");

		ReactDashboardControl yieldsNothing = createDashboard(_context,
			label("if($%1$s == \"a\", null, if($%1$s == \"b\", \"\", \"Tile\"))".formatted(ELEMENT_AS)), "");
		yieldsNothing.attach();
		assertNamed(yieldsNothing, tileId("a"), "a");
		assertNamed(yieldsNothing, tileId(BIG), BIG);
	}

	/**
	 * A tile whose label script yields nothing for an object without a label is moved, opened and
	 * offered to be added under a general name, never under its id.
	 */
	public void testUnnamedObject() throws Exception {
		inUserContext(() -> {
			_names.set(List.of(""));
			CommandScope scope = new CommandScope(List.of());
			ReactDashboardControl dashboard =
				createDashboard(_context.withScope(CommandScope.class, scope), label("null"), "");
			dashboard.attach();

			String unnamed = Resources.getInstance().getString(I18NConstants.UNNAMED_TILE);
			assertNamed(dashboard, tileId(""), unnamed);
			assertEquals(unnamed, tileCommand(scope, tileId("")).getLabel());
		});
	}

	/**
	 * The label of the command takes precedence over the name of the tile where the tile is
	 * activated, not where it is moved.
	 */
	public void testCommandLabel() throws Exception {
		ReactDashboardControl dashboard = createDashboard(_context, label(TILE_NAME_SCRIPT),
			"label=\"class.com.top_logic.layout.view.I18NConstants.TABLE_EXPORT_EXCEL\"");
		dashboard.attach();

		Map<?, ?> tile = tile(dashboard, tileId("a"));
		assertEquals("Tile a", tile.get(TILE_LABEL));
		Map<?, ?> action = (Map<?, ?>) tile.get(TILE_ACTION);
		assertEquals(
			Resources.getInstance().getString(com.top_logic.layout.view.I18NConstants.TABLE_EXPORT_EXCEL),
			action.get(ItemAction.LABEL));
	}

	/**
	 * When the object changes, the tile is opened, moved and offered to be added under the name the
	 * label script computes from the changed object.
	 */
	public void testNameFollowsTheObject() throws Exception {
		GlobalModelEventForwarder modelScope = CommittedModelChanges.modelScope();
		TLModule module = CommittedModelChanges.createModule(modelScope, "test.tiles.before");
		try {
			inUserContext(() -> {
				ViewContext context = new DefaultViewContext(new ScopedReactContext(modelScope));
				context.registerChannel(NAMES, _names);
				CommandScope scope = new CommandScope(List.of());
				_names.set(List.of(module));
				ReactDashboardControl dashboard = createDashboard(context.withScope(CommandScope.class, scope),
					label("\"Module \" + $%s.get(`tl.model:TLNamedPart#name`)".formatted(ELEMENT_AS)), "");
				dashboard.attach();
				String id = OBJECTS + TileListElement.TILE_ID_SEPARATOR + TileListElement.objectKey(module);
				assertNamed(dashboard, id, "Module test.tiles.before");

				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					module.setName("test.tiles.after");
					tx.commit();
				}
				modelScope.synthesizeModelEvents();

				assertNamed(dashboard, id, "Module test.tiles.after");
				assertEquals("The tile is offered to be added under its current name.", "Module test.tiles.after",
					tileCommand(scope, id).getLabel());
				dashboard.detach();
			});
		} finally {
			CommittedModelChanges.deleteModule(modelScope, module);
		}
	}

	/**
	 * Checks that the given tile is both moved and opened under the given name.
	 */
	private static void assertNamed(ReactDashboardControl dashboard, String tileId, String name) {
		Map<?, ?> tile = tile(dashboard, tileId);
		assertEquals(name, tile.get(TILE_LABEL));
		Map<?, ?> action = (Map<?, ?>) tile.get(TILE_ACTION);
		assertEquals(Resources.getInstance().getString(I18NConstants.TILE_ACTIVATE__TITLE.fill(name)),
			action.get(ItemAction.LABEL));
	}

	private static void activate(ReactDashboardControl dashboard, String name) {
		assertNull(CommandFailures.outcome(() -> dashboard.executeClientCommand(
			ReactDashboardControl.ACTIVATE_COMMAND, Map.of(ActivateTileArguments.TILE_ID, tileId(name)))));
	}

	private static String tileId(String name) {
		return OBJECTS + TileListElement.TILE_ID_SEPARATOR + name;
	}

	private static CommandModel tileCommand(CommandScope scope, String tileId) {
		for (CommandModel command : scope.getAllCommands()) {
			if (CommandCliques.DASHBOARD_TILES.equals(command.getClique())
				&& (DashboardCommandModel.SHOW_TILE_COMMAND_PREFIX + tileId).equals(command.getName())) {
				return command;
			}
		}
		return null;
	}

	private static void inUserContext(Runnable test) {
		TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), () -> {
			PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
			pc.setJSONValue(ORDER_KEY, null);
			pc.setJSONValue("dashboard.tileVisibility." + DASHBOARD, null);
			test.run();
		});
	}

	private static List<String> tileIds(ReactDashboardControl dashboard) {
		List<String> result = new ArrayList<>();
		for (Object child : children(dashboard)) {
			result.add((String) ((Map<?, ?>) child).get(TILE_ID));
		}
		return result;
	}

	private static Object controlId(ReactDashboardControl dashboard, String tileId) {
		return ((Map<?, ?>) tile(dashboard, tileId).get(TILE_CONTROL)).get(ChildControl.CONTROL_ID__PROP);
	}

	private static Map<?, ?> tile(ReactDashboardControl dashboard, String tileId) {
		for (Object child : children(dashboard)) {
			Map<?, ?> tile = (Map<?, ?>) child;
			if (tileId.equals(tile.get(TILE_ID))) {
				return tile;
			}
		}
		throw new AssertionError("No tile '" + tileId + "' in the dashboard.");
	}

	private static List<?> children(ReactDashboardControl dashboard) {
		String state = dashboard.stateAsJSON();
		try {
			return (List<?>) ((Map<?, ?>) JSON.fromString(state)).get(CHILDREN);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a dashboard: " + state, ex);
		}
	}

	/** The attribute configuring the given label script for the computed tiles. */
	private static String label(String script) {
		return TileListElement.Config.LABEL + "='" + script + "'";
	}

	private static ReactDashboardControl createDashboard(ViewContext context) {
		return createDashboard(context, label(TILE_NAME_SCRIPT), "");
	}

	/**
	 * Creates the dashboard with the given additional attributes of the computed tiles and of the
	 * command activating them.
	 */
	private static ReactDashboardControl createDashboard(ViewContext context, String tilesAttributes,
			String commandAttributes) {
		return createView(context, """
			<view>
				<dashboard id="%s">
					<tile id="%s" label="class.com.top_logic.layout.view.element.I18NConstants.UNNAMED_TILE" width="half">
						<stack/>
					</tile>
					<tiles id="%s"
						inputs="%s"
						items="$%s"
						element-as="%s"
						width='if($%s == "%s", "full", "quarter")'
						row-span='if($%s == "%s", 2, 1)'
						%s
					>
						<text input="element"/>
						<action class="%s" %s>
							<executability>
								<%s expr='if($%s == "%s", "%s")'/>
							</executability>
							<action class="%s"/>
						</action>
					</tiles>
					<tile id="%s" label="class.com.top_logic.layout.view.element.I18NConstants.UNNAMED_TILE" width="half">
						<stack/>
					</tile>
				</dashboard>
			</view>
			""".formatted(DASHBOARD, FIRST, OBJECTS, NAMES, NAMES, ELEMENT_AS,
			ELEMENT_AS, BIG, ELEMENT_AS, BIG, tilesAttributes,
			GenericViewCommand.class.getName(), commandAttributes,
			DisabledIf.Config.TAG_NAME, ELEMENT_AS, LOCKED, LOCKED_REASON,
			ArgumentsProbe.class.getName(), LAST));
	}

	/**
	 * Creates the dashboard of the given view.
	 */
	private static ReactDashboardControl createView(ViewContext context, String view) {
		try {
			ViewElement.Config config =
				ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
			DefaultInstantiationContext instantiation =
				new DefaultInstantiationContext(TestDashboardComputedTiles.class);
			DashboardElement element = (DashboardElement) instantiation.getInstance(config.getContent());
			instantiation.checkErrors();
			return (ReactDashboardControl) element.createControl(context);
		} catch (ConfigurationException ex) {
			throw new AssertionError("The dashboard view does not parse.", ex);
		}
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The objects, the sizes and the rules are TL-Script expressions, which need the
	 *           application model and the {@link com.top_logic.knowledge.service.KnowledgeBase};
	 *           whether the layout may be edited depends on the account logged in, which the
	 *           {@link PersonManager} provides.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDashboardComputedTiles.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, PersonManager.Module.INSTANCE));
	}

}
