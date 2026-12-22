/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.OptionOrder;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.view.form.SelectControlProvider;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests for {@link SelectControlProvider} - the shape the options of a select field are offered in,
 * and what the client is handed to draw it with.
 */
public class TestSelectControlProvider extends TestCase {

	/** Label of the built field, which decides no display. */
	private static final String LABEL = "Colors";

	/** The options the fields under test are picked from. */
	private static final List<String> OPTIONS = List.of("red", "green", "blue");

	/** Options given in an order that is not the alphabetical one. */
	private static final List<String> FRUITS = List.of("pear", "apple", "fig");

	/** {@link #FRUITS} sorted by label. */
	private static final List<String> FRUITS_BY_LABEL = List.of("apple", "fig", "pear");

	/**
	 * Labels the field states for {@link #FRUITS}, sorting in neither the given order, nor the order
	 * of the keys, nor the order of {@link #CONTROL_LABELS}.
	 */
	private static final Map<String, String> FIELD_LABELS =
		Map.of("pear", "b pear", "apple", "c apple", "fig", "a fig");

	/** {@link #FRUITS} sorted by {@link #FIELD_LABELS}. */
	private static final List<String> FRUITS_BY_FIELD_LABEL = List.of("a fig", "b pear", "c apple");

	/** Labels configured at the control for {@link #FRUITS}, see {@link ControlLabels}. */
	private static final Map<String, String> CONTROL_LABELS =
		Map.of("pear", "A pear", "apple", "C apple", "fig", "B fig");

	/** {@link #FRUITS} sorted by {@link #CONTROL_LABELS}. */
	private static final List<String> FRUITS_BY_CONTROL_LABEL = List.of("A pear", "B fig", "C apple");

	/**
	 * Options of which {@link #colorGroup(Object)} puts some in the group {@link #BRIGHT}, some in
	 * the group {@link #DARK}, and one in no group, in an order that is neither alphabetical nor
	 * grouped.
	 */
	private static final List<String> COLORS = List.of("red", "blue", "white", "yellow", "green");

	/** Heading of the group of {@code red} and {@code yellow}. */
	private static final String BRIGHT = "bright";

	/** Heading of the group of {@code blue} and {@code green}. */
	private static final String DARK = "dark";

	/** Heading of the group of {@code black}, which is no option of {@link #COLORS}. */
	private static final String MUTED = "muted";

	/** Reference to {@link #colorGroup(Object)} as value of the group-by property. */
	private static final String COLOR_GROUP = TestSelectControlProvider.class.getName() + "#colorGroup";

	/** The state key telling the client whether it holds the option list. */
	private static final String OPTIONS_LOADED = "optionsLoaded";

	/** The state key carrying the option list. */
	private static final String OPTION_LIST = "options";

	/** The state key naming the shape the options are offered in. */
	private static final String DISPLAY = "display";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;

		super.tearDown();
	}

	/** Without a display stated, the options are offered in a list that opens on demand. */
	public void testTheOptionsAreOfferedInADropdownByDefault() {
		assertNull(new SelectControlProvider().getDisplay());
		assertNull(provider(null).getDisplay());
		assertEquals(SelectDisplay.DROPDOWN, control(provider(null)).getDisplay());
		assertEquals(SelectDisplay.DROPDOWN, control(new SelectControlProvider()).getDisplay());
	}

	/** A provider stating no display offers the options in the shape the field asks for. */
	public void testTheFieldDecidesWhereTheConfigurationSaysNothing() {
		ReactDropdownSelectControl control =
			control(provider(null), SelectDisplay.RADIO, Orientation.HORIZONTAL);

		assertEquals(SelectDisplay.RADIO, control.getDisplay());
		assertEquals(Orientation.HORIZONTAL, control.getOrientation());
	}

	/** A configured display and orientation override what the field says, so one field deviates. */
	public void testTheConfigurationOverridesTheField() {
		ReactDropdownSelectControl dropdown =
			control(provider(SelectDisplay.DROPDOWN), SelectDisplay.RADIO, Orientation.HORIZONTAL);
		assertEquals(SelectDisplay.DROPDOWN, dropdown.getDisplay());

		ReactDropdownSelectControl vertical = control(provider(SelectDisplay.RADIO, Orientation.VERTICAL, true),
			SelectDisplay.RADIO, Orientation.HORIZONTAL);
		assertEquals(SelectDisplay.RADIO, vertical.getDisplay());
		assertEquals(Orientation.VERTICAL, vertical.getOrientation());
	}

	/** A configured orientation reaches the group of radio buttons. */
	public void testTheConfiguredOrientationReachesTheControl() {
		assertEquals(Orientation.VERTICAL, control(provider(SelectDisplay.RADIO)).getOrientation());
		assertEquals(Orientation.HORIZONTAL,
			control(provider(SelectDisplay.RADIO, Orientation.HORIZONTAL, true)).getOrientation());
	}

	/** A list stated without filter offers no input to filter its options by. */
	public void testTheConfiguredFilterReachesTheControl() {
		assertTrue(control(provider(null)).hasFilter());
		assertTrue(new SelectControlProvider().hasFilter());
		assertFalse(control(provider(null, null, false)).hasFilter());
	}

	/** A list that opens on demand is drawn by the component that can open one. */
	public void testADropdownIsDrawnByTheDropdownComponent() {
		assertEquals("TLDropdownSelect", control(provider(null)).getReactModule());
	}

	/**
	 * A list that opens on demand is not handed its options: it asks for them the first time it is
	 * opened, so an option list that is expensive to build is built only where it is read.
	 */
	public void testADropdownIsNotHandedItsOptions() {
		ReactDropdownSelectControl control = control(provider(null));

		assertEquals(Boolean.FALSE, control.scriptingScalarState().get(OPTIONS_LOADED));
		assertNull("The list the client does not hold is not sent to it.",
			control.scriptingScalarState().get(OPTION_LIST));
	}

	/** A cloud of toggles and a bar of segments are drawn by components of their own. */
	public void testEachDisplayIsDrawnByItsOwnComponent() {
		assertEquals("TLOptionChips", control(provider(SelectDisplay.CHIPS)).getReactModule());
		assertEquals("TLSegmentedChoice", control(provider(SelectDisplay.SEGMENTED)).getReactModule());
	}

	/**
	 * A display showing every option is handed the complete list right away: it has nothing to open
	 * at which it could ask for it.
	 */
	public void testADisplayShowingEveryOptionIsHandedTheOptions() {
		assertOptionsHandedOver(control(provider(SelectDisplay.CHIPS)));
		assertOptionsHandedOver(control(provider(SelectDisplay.SEGMENTED)));
	}

	/** The client is told which shape to draw by the name the shape is configured under. */
	public void testTheDisplayReachesTheClientByItsName() {
		assertTrue("A list that opens on demand is the shape a select field has anyway.",
			!state(control(provider(null))).contains(quoted(DISPLAY)));
		assertTrue("The cloud of toggles names itself in the state.",
			state(control(provider(SelectDisplay.CHIPS)))
				.contains(quoted(DISPLAY) + ":" + quoted(SelectDisplay.CHIPS.getExternalName())));
		assertTrue("The bar of segments names itself in the state.",
			state(control(provider(SelectDisplay.SEGMENTED)))
				.contains(quoted(DISPLAY) + ":" + quoted(SelectDisplay.SEGMENTED.getExternalName())));
	}

	/**
	 * The shape is how the field looks, not what it says: it is left out of what a headless
	 * interface reads, which sees the same options and the same value in every shape.
	 */
	public void testTheDisplayIsNotPartOfWhatTheFieldSays() {
		assertNull(control(provider(SelectDisplay.CHIPS)).scriptingScalarState().get(DISPLAY));
	}

	/** The display is configured by the name each shape is known by in a view. */
	public void testTheConfiguredDisplayIsReadFromItsName() throws Exception {
		assertEquals(SelectDisplay.CHIPS, readDisplay(SelectDisplay.CHIPS));
		assertEquals(SelectDisplay.SEGMENTED, readDisplay(SelectDisplay.SEGMENTED));
		assertEquals(SelectDisplay.DROPDOWN, readDisplay(SelectDisplay.DROPDOWN));
	}

	/** A configuration stating no display leaves the shape to the field. */
	public void testTheUnconfiguredDisplayFollowsTheField() throws Exception {
		SelectControlProvider.Config config = readConfig("<input-control/>");

		assertNull(config.getDisplay());
		assertNull(config.getOrientation());
		assertNull(config.getOrder());
		assertTrue(config.hasFilter());
	}

	/** Orientation and filter are configured by the names they are known by in a view. */
	public void testOrientationAndFilterAreReadFromTheirNames() throws Exception {
		SelectControlProvider.Config config = readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.RADIO.getExternalName() + "' "
			+ SelectControlProvider.Config.ORIENTATION + "='" + Orientation.HORIZONTAL.getExternalName() + "' "
			+ SelectControlProvider.Config.FILTER + "='false'/>");

		assertEquals(SelectDisplay.RADIO, config.getDisplay());
		assertEquals(Orientation.HORIZONTAL, config.getOrientation());
		assertFalse(config.hasFilter());
	}

	/** Without an order configured or asked for by the field, the options are offered as given. */
	public void testTheOptionsAreOfferedAsGivenWhereNothingAsksForAnOrder() throws Exception {
		SelectControlProvider provider = instantiate(readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.CHIPS.getExternalName() + "'/>"));

		assertNull(provider.getOrder());
		assertEquals(FRUITS, offered(fruits(provider, null)));
	}

	/** A configured order by label sorts the options, although the field asks for none. */
	public void testAConfiguredOrderByLabelSortsTheOptions() throws Exception {
		SelectControlProvider provider = instantiate(orderConfig(OptionOrder.BY_LABEL));

		assertEquals(OptionOrder.BY_LABEL, provider.getOrder());
		assertEquals(FRUITS_BY_LABEL, offered(fruits(provider, null)));
	}

	/** A configured order as given keeps the given order, although the field asks for a sorted one. */
	public void testAConfiguredOrderAsGivenOverridesTheField() throws Exception {
		SelectControlProvider provider = instantiate(orderConfig(OptionOrder.AS_GIVEN));

		assertEquals(OptionOrder.AS_GIVEN, provider.getOrder());
		assertEquals(FRUITS, offered(fruits(provider, byLabel())));
	}

	/** Without an order configured, the order the field asks for applies. */
	public void testTheFieldDecidesTheOrderWhereTheConfigurationSaysNothing() throws Exception {
		assertEquals(FRUITS_BY_LABEL, offered(fruits(provider(SelectDisplay.CHIPS), byLabel())));
	}

	/** Labels the field states for its options label the options handed to the client. */
	public void testTheOptionLabelsOfTheFieldLabelTheOptions() {
		FieldSpec field = FieldSpec.of(String.class, LABEL)
			.setOptionLabels(option -> option.toString().toUpperCase());
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, FRUITS, false);

		ReactControl control = provider(SelectDisplay.CHIPS).createControl(_context, field, model);

		assertEquals(List.of("PEAR", "APPLE", "FIG"), offered((ReactDropdownSelectControl) control));
	}

	/**
	 * Labels configured at the control label the options, although the field states labels of its
	 * own.
	 */
	public void testTheOptionLabelsOfTheControlOverrideTheField() throws Exception {
		SelectControlProvider provider = instantiate(labelsConfig(null));

		assertTrue(provider.getOptionLabels() instanceof ControlLabels);
		assertEquals(List.of("A pear", "C apple", "B fig"), offered(labeledFruits(provider, null)));
	}

	/** Without labels configured at the control, the provider follows the labels of the field. */
	public void testTheUnconfiguredOptionLabelsFollowTheField() throws Exception {
		assertNull(new SelectControlProvider().getOptionLabels());
		assertNull(readConfig("<input-control/>").getOptionLabels());
		assertEquals(List.of("b pear", "c apple", "a fig"),
			offered(labeledFruits(provider(SelectDisplay.CHIPS), null)));
	}

	/**
	 * An order by label configured at the control sorts by the labels the field states, not by the
	 * keys.
	 */
	public void testAConfiguredOrderByLabelSortsByTheDisplayedLabels() throws Exception {
		SelectControlProvider provider = instantiate(orderConfig(OptionOrder.BY_LABEL));

		assertEquals(FRUITS_BY_FIELD_LABEL, offered(labeledFruits(provider, null)));
	}

	/**
	 * An order by label the field asks for sorts by the labels configured at the control, although it
	 * was made for other labels.
	 */
	public void testTheOrderOfTheFieldSortsByTheLabelsOfTheControl() throws Exception {
		SelectControlProvider provider = instantiate(labelsConfig(null));

		assertEquals(FRUITS_BY_CONTROL_LABEL,
			offered(labeledFruits(provider, LabelComparator.newCachingInstance(fieldLabels()))));
		assertEquals(FRUITS_BY_CONTROL_LABEL,
			offered(labeledFruits(instantiate(labelsConfig(OptionOrder.BY_LABEL)), null)));
	}

	/**
	 * Grouped options as given are sent group by group, the groups in the order of their first
	 * option, each option naming its group, the options without group last in a group without
	 * heading.
	 */
	public void testOptionsAreSentInGroupsInTheOrderOfTheirFirstOption() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP));
		assertTrue(provider.hasGroups());

		ReactDropdownSelectControl control = colors(provider, null);

		assertTrue(control.hasGroups());
		assertEquals(List.of("red", "yellow", "blue", "green", "white"), offered(control));
		assertEquals(Arrays.asList(BRIGHT, DARK, null), groups(control));
		assertEquals(List.of(0, 0, 1, 1, 2), optionGroups(control));
	}

	/** Where the options are sorted by label, the groups are sorted by their headings. */
	public void testGroupsAreSortedByHeadingWhereTheOptionsAreSortedByLabel() throws Exception {
		SelectControlProvider provider =
			instantiate(groupConfig(SelectDisplay.CHIPS, OptionOrder.BY_LABEL, COLOR_GROUP));

		ReactDropdownSelectControl control = colors(provider, null);

		assertEquals(Arrays.asList(BRIGHT, DARK, null), groups(control));
		assertEquals(List.of("red", "yellow", "blue", "green", "white"), offered(control));
		assertEquals(List.of(0, 0, 1, 1, 2), optionGroups(control));
	}

	/**
	 * Where the options are sorted by another order than their labels, the groups follow the first
	 * option of each group in that order.
	 */
	public void testGroupsFollowAnOrderNotByLabel() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP));

		ReactDropdownSelectControl control = colors(provider, Comparator.naturalOrder());

		assertEquals(Arrays.asList(DARK, BRIGHT, null), groups(control));
		assertEquals(List.of("blue", "green", "red", "yellow", "white"), offered(control));
	}

	/** A list that opens on demand receives the groups with the options it asks for. */
	public void testADropdownReceivesTheGroupsWithItsOptions() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.DROPDOWN, null, COLOR_GROUP));
		ReactDropdownSelectControl control = colors(provider, null);
		assertEquals("Without options and values, there is no group.", List.of(), groups(control));

		control.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());

		assertEquals(List.of("red", "yellow", "blue", "green", "white"), offered(control));
		assertEquals(Arrays.asList(BRIGHT, DARK, null), groups(control));
	}

	/** Without a group function, the options are sent as they are, without groups. */
	public void testWithoutGroupByTheOptionsHaveNoGroups() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, null));
		assertFalse(provider.hasGroups());

		ReactDropdownSelectControl control = colors(provider, null);

		assertFalse(control.hasGroups());
		assertEquals(COLORS, offered(control));
		assertNull(control.scriptingScalarState().get(DropdownSelectState.GROUPS__PROP));
		assertFalse(state(control).contains(quoted(DropdownSelectState.GROUPS__PROP)));
		assertFalse(state(control).contains(quoted(DropdownSelectState.Option.GROUP__PROP)));
	}

	/**
	 * A group function written as TL-Script groups the options.
	 *
	 * <p>
	 * Runs in the system context: the script is compiled against the application model, which
	 * reads the knowledge base.
	 * </p>
	 */
	public void testAScriptGroupsTheOptions() throws Throwable {
		ThreadContext.<Void, Throwable, Exception> inSystemContext(TestSelectControlProvider.class, () -> {
			checkScriptGroupsTheOptions();
			return null;
		});
	}

	private void checkScriptGroupsTheOptions() throws Exception {
		SelectControlProvider.Config config = groupConfig(SelectDisplay.CHIPS, null,
			"option -> $option == 'red' || $option == 'yellow' ? '" + BRIGHT + "' : null");
		assertNotNull(config.getGroupBy());

		ReactDropdownSelectControl control = colors(instantiate(config), null);

		assertEquals(List.of("red", "yellow", "blue", "white", "green"), offered(control));
		assertEquals(Arrays.asList(BRIGHT, null), groups(control));
	}

	/**
	 * The preview of grouped values writes each group after its heading, the groups in the order
	 * of the options, the values without group last.
	 */
	public void testThePreviewWritesTheValuesInGroups() throws Exception {
		List<String> values = List.of("white", "green", "red", "blue");
		FieldSpec field = FieldSpec.of(String.class, LABEL);

		assertEquals("white, green, red, blue",
			instantiate(groupConfig(SelectDisplay.CHIPS, null, null)).previewText(field, values));
		assertEquals(DARK + ": green, blue; " + BRIGHT + ": red; white",
			instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP)).previewText(field, values));
		assertEquals(BRIGHT + ": red; " + DARK + ": blue, green; white",
			instantiate(groupConfig(SelectDisplay.CHIPS, OptionOrder.BY_LABEL, COLOR_GROUP))
				.previewText(field, values));
		assertEquals(BRIGHT + ": red",
			instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP)).previewText(field, "red"));
		assertEquals("red",
			instantiate(groupConfig(SelectDisplay.CHIPS, null, null)).previewText(field, "red"));
	}

	/**
	 * The options and the chosen values name their groups in one list, so that an option the client
	 * copies into the value keeps its group; the values keep their order.
	 */
	public void testTheOptionsAndTheValuesNameTheirGroupsInOneList() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP));
		ReactDropdownSelectControl control = chosenColors(provider, List.of("white", "green", "red", "blue"));

		assertEquals(Arrays.asList(BRIGHT, DARK, null), groups(control));
		assertEquals(List.of("red", "yellow", "blue", "green", "white"), offered(control));
		assertEquals(List.of(0, 0, 1, 1, 2), optionGroups(control));
		assertEquals(List.of("white", "green", "red", "blue"), valueLabels(control));
		assertEquals(List.of(2, 1, 0, 1), valueGroups(control));
	}

	/**
	 * A chosen value that is no option gets its group in the list of the options: after the
	 * groups of the options, before the group without heading.
	 */
	public void testAValueThatIsNoOptionGetsItsGroup() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP));
		ReactDropdownSelectControl control = chosenColors(provider, List.of("black", "white", "red"));

		assertEquals(Arrays.asList(BRIGHT, DARK, MUTED, null), groups(control));
		assertEquals(List.of(0, 0, 1, 1, 3), optionGroups(control));
		assertEquals(List.of(2, 3, 0), valueGroups(control));
	}

	/**
	 * A value adding a group moves the group without heading: the options the client holds are
	 * sent anew naming their groups in the changed list.
	 */
	public void testAValueAddingAGroupRenumbersTheGroupsOfTheOptions() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP));
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of("white"), COLORS, true);
		ReactDropdownSelectControl control =
			(ReactDropdownSelectControl) provider.createControl(_context, FieldSpec.of(String.class, LABEL), model);
		assertEquals(List.of(0, 0, 1, 1, 2), optionGroups(control));

		model.setValue(List.of("white", "black"));

		assertEquals(Arrays.asList(BRIGHT, DARK, MUTED, null), groups(control));
		assertEquals(List.of(0, 0, 1, 1, 3), optionGroups(control));
		assertEquals(List.of(3, 2), valueGroups(control));
	}

	/**
	 * Before a list opening on demand holds its options, the groups cover the chosen values only;
	 * with the options, the list covers both.
	 */
	public void testWithoutOptionsTheGroupsCoverTheValues() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.DROPDOWN, null, COLOR_GROUP));
		ReactDropdownSelectControl control = chosenColors(provider, List.of("white", "green", "red", "blue"));

		assertEquals(Arrays.asList(DARK, BRIGHT, null), groups(control));
		assertEquals(List.of(2, 0, 1, 0), valueGroups(control));

		control.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Map.of());

		assertEquals(Arrays.asList(BRIGHT, DARK, null), groups(control));
		assertEquals(List.of(0, 0, 1, 1, 2), optionGroups(control));
		assertEquals(List.of(2, 1, 0, 1), valueGroups(control));
	}

	/** Without a group function, the values are sent without groups. */
	public void testWithoutGroupByTheValuesHaveNoGroups() throws Exception {
		SelectControlProvider provider = instantiate(groupConfig(SelectDisplay.CHIPS, null, null));
		ReactDropdownSelectControl control = chosenColors(provider, List.of("white", "green"));

		assertNull(control.scriptingScalarState().get(DropdownSelectState.GROUPS__PROP));
		assertEquals(Arrays.asList(null, null), valueGroups(control));
	}

	/**
	 * A shape showing every option needs more than a single line where its options stand in
	 * groups or one below the other; a dropdown and options side by side without groups do not.
	 */
	public void testAShapeShowingTheOptionsInGroupsOrVerticallyIsLarge() throws Exception {
		FieldSpec field = FieldSpec.of(String.class, LABEL);

		assertFalse(instantiate(groupConfig(SelectDisplay.CHIPS, null, null)).isLarge(field));
		assertFalse(instantiate(groupConfig(SelectDisplay.SEGMENTED, null, null)).isLarge(field));
		assertTrue(instantiate(groupConfig(SelectDisplay.CHIPS, null, COLOR_GROUP)).isLarge(field));
		assertTrue(instantiate(groupConfig(SelectDisplay.SEGMENTED, null, COLOR_GROUP)).isLarge(field));
		assertFalse(instantiate(groupConfig(SelectDisplay.DROPDOWN, null, COLOR_GROUP)).isLarge(field));
		assertFalse(instantiate(groupConfig(SelectDisplay.DROPDOWN, null, null)).isLarge(field));
		assertTrue(instantiate(groupConfig(SelectDisplay.RADIO, null, null)).isLarge(field));
		assertFalse(instantiate(readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.RADIO.getExternalName() + "' "
			+ SelectControlProvider.Config.ORIENTATION + "='horizontal'/>")).isLarge(field));
		assertTrue(instantiate(readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.RADIO.getExternalName() + "' "
			+ SelectControlProvider.Config.ORIENTATION + "='horizontal' "
			+ SelectControlProvider.Config.GROUP_BY + "=\"" + COLOR_GROUP + "\"/>")).isLarge(field));
		// The field decides the shape where the configuration states none.
		assertTrue(instantiate(readConfig("<input-control/>"))
			.isLarge(FieldSpec.of(String.class, LABEL).setSelectDisplay(SelectDisplay.RADIO)));
		assertFalse(instantiate(readConfig("<input-control/>")).isLarge(field));
	}

	/**
	 * An option whose group the user may not read stands in the group without heading, in the
	 * options as in the preview, instead of aborting them.
	 */
	public void testAnOptionWithDeniedGroupStandsInTheGroupWithoutHeading() throws Exception {
		SelectControlProvider provider = instantiate(
			groupConfig(SelectDisplay.CHIPS, null, TestSelectControlProvider.class.getName() + "#deniedRedGroup"));

		ReactDropdownSelectControl control = colors(provider, null);

		assertEquals(List.of("blue", "green", "yellow", "red", "white"), offered(control));
		assertEquals(Arrays.asList(DARK, BRIGHT, null), groups(control));
		assertEquals(DARK + ": blue; " + BRIGHT + ": yellow; red, white",
			provider.previewText(FieldSpec.of(String.class, LABEL), List.of("red", "blue", "yellow", "white")));
	}

	/**
	 * The group of a color as {@link #colorGroup(Object)}, but denying the read of the group of
	 * red.
	 */
	public static Object deniedRedGroup(Object option) {
		if ("red".equals(option)) {
			throw ReadDenied.INSTANCE;
		}
		return colorGroup(option);
	}

	/**
	 * The group of a color of {@link #COLORS}: {@link #BRIGHT} for red and yellow, {@link #DARK}
	 * for blue and green, {@link #MUTED} for black, none for the others.
	 */
	public static Object colorGroup(Object option) {
		switch ((String) option) {
			case "red":
			case "yellow":
				return BRIGHT;
			case "blue":
			case "green":
				return DARK;
			case "black":
				return MUTED;
			default:
				return null;
		}
	}

	/**
	 * The configuration of a provider offering its options in the given shape and order, grouped
	 * by the given function.
	 *
	 * @param order
	 *        The order of the options, {@code null} for the one of the field.
	 * @param groupBy
	 *        The group function, {@code null} for no groups.
	 */
	private static SelectControlProvider.Config groupConfig(SelectDisplay display, OptionOrder order,
			String groupBy) throws Exception {
		return readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + display.getExternalName() + "'"
			+ (order == null ? "" : " " + SelectControlProvider.Config.ORDER + "='" + order.getExternalName() + "'")
			+ (groupBy == null ? "" : " " + SelectControlProvider.Config.GROUP_BY + "=\"" + groupBy + "\"")
			+ "/>");
	}

	/**
	 * The control the given provider builds for a field picked from {@link #COLORS} that asks for
	 * the given order of its options.
	 */
	private ReactDropdownSelectControl colors(SelectControlProvider provider, Comparator<?> fieldOrder) {
		FieldSpec field = FieldSpec.of(String.class, LABEL).setOptionOrder(fieldOrder);
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, COLORS, true);

		return (ReactDropdownSelectControl) provider.createControl(_context, field, model);
	}

	/**
	 * The control the given provider builds for a multi-valued field picked from {@link #COLORS}
	 * holding the given values.
	 */
	private ReactDropdownSelectControl chosenColors(SelectControlProvider provider, List<String> values) {
		FieldSpec field = FieldSpec.of(String.class, LABEL);
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(values, COLORS, true);

		return (ReactDropdownSelectControl) provider.createControl(_context, field, model);
	}

	/** The headings of the groups the given control hands to its client under the given key. */
	private static List<String> headings(ReactDropdownSelectControl control, String key) {
		List<?> groups = (List<?>) control.scriptingScalarState().get(key);
		assertNotNull("The client is handed the groups.", groups);
		List<String> result = new ArrayList<>();
		for (Object group : groups) {
			result.add((String) ((Map<?, ?>) group).get(DropdownSelectState.OptionGroup.LABEL__PROP));
		}
		return result;
	}

	/** The labels of the values the given control hands to its client, in the order handed over. */
	private static List<Object> valueLabels(ReactDropdownSelectControl control) {
		List<Object> result = new ArrayList<>();
		for (Object value : (List<?>) control.scriptingScalarState().get(FieldState.VALUE__PROP)) {
			result.add(((Map<?, ?>) value).get(DropdownSelectState.Option.LABEL__PROP));
		}
		return result;
	}

	/** The groups the values the given control hands to its client name, in the order handed over. */
	private static List<Object> valueGroups(ReactDropdownSelectControl control) {
		List<Object> result = new ArrayList<>();
		for (Object value : (List<?>) control.scriptingScalarState().get(FieldState.VALUE__PROP)) {
			result.add(((Map<?, ?>) value).get(DropdownSelectState.Option.GROUP__PROP));
		}
		return result;
	}

	/** The headings of the groups the given control hands to its client, in the order handed over. */
	private static List<String> groups(ReactDropdownSelectControl control) {
		return headings(control, DropdownSelectState.GROUPS__PROP);
	}

	/** The groups the options the given control hands to its client name, in the order handed over. */
	private static List<Object> optionGroups(ReactDropdownSelectControl control) {
		List<Object> result = new ArrayList<>();
		for (Object option : (List<?>) control.scriptingScalarState().get(OPTION_LIST)) {
			result.add(((Map<?, ?>) option).get(DropdownSelectState.Option.GROUP__PROP));
		}
		return result;
	}

	/**
	 * The configuration of a provider offering its options as chips labeled by {@link ControlLabels},
	 * in the given order or the one of the field if {@code null} is given.
	 */
	private static SelectControlProvider.Config labelsConfig(OptionOrder order) throws Exception {
		return readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.CHIPS.getExternalName() + "'"
			+ (order == null ? "" : " " + SelectControlProvider.Config.ORDER + "='" + order.getExternalName() + "'")
			+ "><" + SelectControlProvider.Config.OPTION_LABELS + " class='" + ControlLabels.class.getName() + "'/>"
			+ "</input-control>");
	}

	/** The labels of {@link #FIELD_LABELS}. */
	private static LabelProvider fieldLabels() {
		return option -> FIELD_LABELS.get(option);
	}

	/**
	 * The control the given provider builds for a field picked from {@link #FRUITS} that states the
	 * labels {@link #FIELD_LABELS} and asks for the given order of its options.
	 */
	private ReactDropdownSelectControl labeledFruits(SelectControlProvider provider, LabelComparator fieldOrder) {
		FieldSpec field = FieldSpec.of(String.class, LABEL)
			.setOptionOrder(fieldOrder)
			.setOptionLabels(fieldLabels());
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, FRUITS, false);

		return (ReactDropdownSelectControl) provider.createControl(_context, field, model);
	}

	/** The configuration of a provider offering its options in the given order, as chips. */
	private static SelectControlProvider.Config orderConfig(OptionOrder order) throws Exception {
		return readConfig("<input-control "
			+ SelectControlProvider.Config.DISPLAY + "='" + SelectDisplay.CHIPS.getExternalName() + "' "
			+ SelectControlProvider.Config.ORDER + "='" + order.getExternalName() + "'/>");
	}

	/** An order sorting the options by their labels. */
	private static LabelComparator byLabel() {
		return LabelComparator.newCachingInstance(MetaResourceProvider.INSTANCE);
	}

	/**
	 * The control the given provider builds for a field picked from {@link #FRUITS} that asks for
	 * the given order of its options.
	 */
	private ReactDropdownSelectControl fruits(SelectControlProvider provider, LabelComparator fieldOrder) {
		FieldSpec field = FieldSpec.of(String.class, LABEL).setOptionOrder(fieldOrder);
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, FRUITS, false);

		ReactControl control = provider.createControl(_context, field, model);
		assertTrue("A selection is made on a select control, but is made on " + control.getClass(),
			control instanceof ReactDropdownSelectControl);
		return (ReactDropdownSelectControl) control;
	}

	/** The labels of the options the given control hands to its client, in the order handed over. */
	private static List<String> offered(ReactDropdownSelectControl control) {
		Map<String, Object> state = control.scriptingScalarState();
		assertEquals("The client is told that it holds the option list.",
			Boolean.TRUE, state.get(OPTIONS_LOADED));
		List<String> result = new ArrayList<>();
		for (Object option : (List<?>) state.get(OPTION_LIST)) {
			result.add((String) ((Map<?, ?>) option).get(DropdownSelectState.Option.LABEL__PROP));
		}
		return result;
	}

	/** The provider the given configuration describes. */
	private static SelectControlProvider instantiate(SelectControlProvider.Config config) {
		return (SelectControlProvider) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(config);
	}

	/** Asserts that the given control holds the complete option list for its client. */
	private void assertOptionsHandedOver(ReactDropdownSelectControl control) {
		Map<String, Object> state = control.scriptingScalarState();

		assertEquals("The client is told that it holds the option list.",
			Boolean.TRUE, state.get(OPTIONS_LOADED));
		assertEquals("Every option is in the list handed over.",
			OPTIONS.size(), ((List<?>) state.get(OPTION_LIST)).size());
	}

	/** The control the given provider builds for a field picked from {@link #OPTIONS}. */
	private ReactDropdownSelectControl control(SelectControlProvider provider) {
		return control(provider, SelectDisplay.DROPDOWN, Orientation.VERTICAL);
	}

	/**
	 * The control the given provider builds for a field picked from {@link #OPTIONS} that asks for
	 * the given shape and direction.
	 */
	private ReactDropdownSelectControl control(SelectControlProvider provider, SelectDisplay fieldDisplay,
			Orientation fieldOrientation) {
		FieldSpec field = FieldSpec.of(String.class, LABEL)
			.setSelectDisplay(fieldDisplay)
			.setSelectOrientation(fieldOrientation);
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, OPTIONS, false);

		ReactControl control = provider.createControl(_context, field, model);
		assertTrue("A selection is made on a select control, but is made on " + control.getClass(),
			control instanceof ReactDropdownSelectControl);
		return (ReactDropdownSelectControl) control;
	}

	/** The state the given control sends to its client. */
	private static String state(ReactDropdownSelectControl control) {
		return control.stateAsJSON();
	}

	/** The given name as it appears in the state sent to the client. */
	private static String quoted(String name) {
		return '"' + name + '"';
	}

	/** A provider configured for the given display, or for none if {@code null} is given. */
	private static SelectControlProvider provider(SelectDisplay display) {
		return provider(display, null, true);
	}

	/**
	 * A provider configured for the given display and orientation, each left unstated if
	 * {@code null} is given, and with or without a filter.
	 */
	private static SelectControlProvider provider(SelectDisplay display, Orientation orientation, boolean filter) {
		SelectControlProvider.Config config =
			TypedConfiguration.newConfigItem(SelectControlProvider.Config.class);
		if (display != null) {
			config.update(config.descriptor().getProperty(SelectControlProvider.Config.DISPLAY), display);
		}
		if (orientation != null) {
			config.update(config.descriptor().getProperty(SelectControlProvider.Config.ORIENTATION), orientation);
		}
		config.update(config.descriptor().getProperty(SelectControlProvider.Config.FILTER), Boolean.valueOf(filter));
		return (SelectControlProvider) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(config);
	}

	/** The display a provider configuration naming the given one declares. */
	private static SelectDisplay readDisplay(SelectDisplay display) throws Exception {
		return readConfig("<input-control " + SelectControlProvider.Config.DISPLAY + "='"
			+ display.getExternalName() + "'/>").getDisplay();
	}

	/** The provider configuration the given XML declares. */
	private static SelectControlProvider.Config readConfig(String xml) throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestSelectControlProvider.class);

		Map<String, ConfigurationDescriptor> descriptors = Collections.singletonMap(
			rootTag(xml), TypedConfiguration.getConfigurationDescriptor(SelectControlProvider.Config.class));

		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		Object result = reader.read();
		context.checkErrors();
		return (SelectControlProvider.Config) result;
	}

	/** The name of the root element of the given XML. */
	private static String rootTag(String xml) {
		int end = xml.indexOf(' ');
		if (end < 0) {
			end = xml.indexOf('/');
		}
		return xml.substring(1, end);
	}

	/**
	 * {@link LabelProvider} configured at the control under test, labeling {@link #FRUITS} by
	 * {@link #CONTROL_LABELS}.
	 */
	public static class ControlLabels implements LabelProvider {

		@Override
		public String getLabel(Object object) {
			return CONTROL_LABELS.get(object);
		}

	}

	/**
	 * Test suite requiring the {@link LabelProviderService} the options are labelled and imaged by,
	 * the {@link ModelResolver} naming an option in what a headless interface reads, and the
	 * {@link SearchBuilder} compiling a group function written as TL-Script, started on a knowledge
	 * base these services depend on.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSelectControlProvider.class,
			ServiceTestSetup.createStarterFactoryForModules(LabelProviderService.Module.INSTANCE,
				ModelResolver.Module.INSTANCE, SearchBuilder.Module.INSTANCE));
	}

}
