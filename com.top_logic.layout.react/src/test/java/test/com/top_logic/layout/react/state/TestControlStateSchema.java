/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.state;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.accordion.AccordionSection;
import com.top_logic.layout.react.control.accordion.ReactAccordionControl;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.KeyStroke;
import com.top_logic.layout.react.control.common.BadgeDisplay;
import com.top_logic.layout.react.control.common.BadgeRole;
import com.top_logic.layout.react.control.common.LinkKind;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.common.ReactAvatarControl;
import com.top_logic.layout.react.control.common.ReactLinkControl;
import com.top_logic.layout.react.control.common.ReactProgressControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.common.TextAppearance;
import com.top_logic.layout.react.control.common.TextOverflow;
import com.top_logic.layout.react.control.common.TextTone;
import com.top_logic.layout.react.control.common.TextVariant;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.InputType;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl.Kind;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.form.ReactPasswordInputControl;
import com.top_logic.layout.react.control.form.ReactSelectFormFieldControl;
import com.top_logic.layout.react.control.form.ReactSliderControl;
import com.top_logic.layout.react.control.form.SliderRange;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.nav.ReactAppBarControl;
import com.top_logic.layout.react.control.nav.ReactAppBarControl.AppBarVariant;
import com.top_logic.layout.react.control.nav.ReactBreadcrumbControl;
import com.top_logic.layout.react.control.nav.ReactBreadcrumbControl.BreadcrumbEntry;
import com.top_logic.layout.react.control.overlay.ReactDialogControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.overlay.ReactPopoverControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.tabbar.ReactTabBarControl;
import com.top_logic.layout.react.control.tabbar.TabDefinition;
import com.top_logic.layout.react.control.toggle.ReactToggleButtonControl;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.AccordionState;
import com.top_logic.layout.react.state.AlertState;
import com.top_logic.layout.react.state.AppBarState;
import com.top_logic.layout.react.state.AvatarState;
import com.top_logic.layout.react.state.Badge;
import com.top_logic.layout.react.state.BreadcrumbState;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.state.CheckboxState;
import com.top_logic.layout.react.state.ChildControl;
import com.top_logic.layout.react.state.DatePickerState;
import com.top_logic.layout.react.state.DialogState;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.state.LinkState;
import com.top_logic.layout.react.state.MenuState;
import com.top_logic.layout.react.state.NumberInputState;
import com.top_logic.layout.react.state.PasswordInputState;
import com.top_logic.layout.react.state.PopoverState;
import com.top_logic.layout.react.state.ProgressState;
import com.top_logic.layout.react.state.SelectState;
import com.top_logic.layout.react.state.SliderState;
import com.top_logic.layout.react.state.SnackbarState;
import com.top_logic.layout.react.state.TabBarState;
import com.top_logic.layout.react.state.TextInputState;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.state.ToggleButtonState;
import com.top_logic.layout.react.state.WindowState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.model.annotate.ui.BooleanPresentation;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;

import de.haumacher.msgbuf.data.ProtocolEnum;

/**
 * Tests that the controls and the state schema in {@code state.proto} agree: every state key a
 * control puts is declared in the message of its component, and every enumeration value it sends is
 * spelled as the schema declares it.
 */
public class TestControlStateSchema extends TestCase {

	/**
	 * The state keys put by the recording controls, including those put from their constructors.
	 */
	private static final Set<String> KEYS = new HashSet<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		KEYS.clear();
	}

	/**
	 * A {@link ReactButtonControl} recording the keys it puts into its state.
	 */
	private static final class RecordingButton extends ReactButtonControl {

		RecordingButton(ReactContext context) {
			super(context, "Label", ctx -> {});
		}

		@Override
		protected void putState(String key, Object value) {
			KEYS.add(key);
			super.putState(key, value);
		}
	}

	/**
	 * A {@link ReactCheckboxControl} recording the keys it puts into its state.
	 */
	private static final class RecordingCheckbox extends ReactCheckboxControl {

		RecordingCheckbox(ReactContext context, BooleanPresentation presentation, boolean triState) {
			super(context, new AbstractFieldModel(Boolean.TRUE), presentation, triState);
		}

		@Override
		protected void putState(String key, Object value) {
			KEYS.add(key);
			super.putState(key, value);
		}

		/** Puts every field key the base class offers setters for. */
		void putFieldKeys() {
			setPlaceholder("placeholder");
			setSubmitListener(value -> {});
			setEditable(false);
			setMandatory(true);
			setHasError(true);
			setHasWarnings(true);
			setErrorMessage("error");
			setHidden(true);
			requestFocus();
			setCssClass("css");
		}
	}

	private static ReactContext createContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/** The ID of the command of a button and a menu entry. */
	private static final String COMMAND_ID = "command-1";

	/**
	 * Every key a {@link ReactButtonControl} puts is a property of {@link ButtonState}, and every
	 * property of {@link ButtonState} is put by some setter of the control.
	 */
	public void testButtonKeys() {
		RecordingButton button = new RecordingButton(createContext());
		button.setDisabled(true);
		button.setActive(true);
		button.setToggle(true);
		button.setImage(null);
		button.setTooltip("tooltip");
		button.setKeyGesture(KeyStroke.ENTER);
		button.setKeyHint(true);
		button.setDisplayMode(ButtonDisplayMode.ICON_LABEL);
		button.setCssClasses("a b");
		button.setAppearance(ButtonAppearance.PRIMARY);
		button.setTone(ButtonTone.DANGER);
		button.setSize(ButtonSize.SMALL);
		button.setNavigateUrl("https://example.com/");
		button.setNavigateNewWindow(true);
		button.setHidden(true);
		button.requestFocus();
		button.setCssClass("css");
		button.setBadge(new BadgeDisplay("3", false, BadgeRole.ERROR, "3 new"));
		button.setFileChooser(FileChooserDisplay.of(".pdf", true));
		button.setCommandId(COMMAND_ID);
		button.setContent(new ReactTextControl(createContext(), "content"));

		assertEquals(properties(ButtonState.class), KEYS);
	}

	/**
	 * Every key a {@link ReactCheckboxControl} puts is a property of {@link CheckboxState}.
	 */
	public void testCheckboxKeys() {
		new RecordingCheckbox(createContext(), BooleanPresentation.SWITCH, false).putFieldKeys();
		new RecordingCheckbox(createContext(), BooleanPresentation.CHECKBOX, true);

		Set<String> undeclared = new HashSet<>(KEYS);
		undeclared.removeAll(properties(CheckboxState.class));
		assertEquals("State keys not declared in the schema.", Set.of(), undeclared);
		assertTrue(KEYS.contains(CheckboxState.TRI_STATE__PROP));
		assertTrue(KEYS.contains(CheckboxState.DISPLAY__PROP));
	}

	/**
	 * The display modes are sent as the schema spells them.
	 */
	public void testButtonDisplayMode() {
		assertSameNames(ButtonDisplayMode.values(), ButtonState.DisplayMode.values(), ButtonState.DisplayMode::valueOf);
	}

	/**
	 * A button and an avatar without a badge send no badge at all; one whose badge is removed
	 * sends {@code null}, which the client reads as absent.
	 */
	public void testNoBadgeIsAbsent() {
		ReactButtonControl button = new ReactButtonControl(createContext(), "label", context -> {
			// No action.
		});
		button.setBadge(null);
		assertFalse(state(button).containsKey(ButtonState.BADGE__PROP));
		button.setBadge(new BadgeDisplay("3", false, BadgeRole.BRAND, null));
		assertEquals(Map.of(Badge.CONTENT__PROP, "3"), state(button).get(ButtonState.BADGE__PROP));
		button.setBadge(null);
		assertNull(state(button).get(ButtonState.BADGE__PROP));

		ReactAvatarControl avatar = new ReactAvatarControl(createContext(), "Anna Meier");
		avatar.setBadge(null);
		assertFalse(state(avatar).containsKey(AvatarState.BADGE__PROP));
	}

	/**
	 * The color roles of a badge are spelled as the schema spells them.
	 */
	public void testBadgeRole() {
		assertSameNames(BadgeRole.values(), Badge.Role.values(), Badge.Role::valueOf);
	}

	/**
	 * Every key of the state of a badge is declared in {@link Badge}.
	 */
	public void testBadgeKeys() {
		Map<String, Object> dot = new BadgeDisplay(null, true, BadgeRole.WARNING, "New entries").toState();
		assertDeclared(dot, Badge.class);
		assertEquals(Set.of(Badge.DOT__PROP, Badge.ROLE__PROP, Badge.LABEL__PROP), dot.keySet());
		assertEquals(Map.of(Badge.CONTENT__PROP, "7"), new BadgeDisplay("7", false, BadgeRole.BRAND, null).toState());
	}

	/**
	 * The appearances are spelled as the schema spells them.
	 */
	public void testButtonAppearance() {
		assertSameNames(ButtonAppearance.values(), ButtonState.Appearance.values(), ButtonState.Appearance::valueOf);
	}

	/**
	 * The tones are spelled as the schema spells them.
	 */
	public void testButtonTone() {
		assertSameNames(ButtonTone.values(), ButtonState.Tone.values(), ButtonState.Tone::valueOf);
	}

	/**
	 * The sizes are spelled as the schema spells them.
	 */
	public void testButtonSize() {
		assertSameNames(ButtonSize.values(), ButtonState.Size.values(), ButtonState.Size::valueOf);
	}

	/**
	 * The presentations of a boolean field are spelled as the schema spells them.
	 */
	public void testCheckboxDisplay() {
		assertSameNames(BooleanPresentation.values(), CheckboxState.Display.values(), CheckboxState.Display::valueOf);
	}

	/**
	 * The kinds of a text field are sent as the schema spells them.
	 */
	public void testTextInputType() {
		assertSameNames(Arrays.asList(InputType.values()), InputType::htmlType, TextInputState.InputType.values(),
			TextInputState.InputType::valueOf);
	}

	/**
	 * The kinds of a date field are sent as the schema spells them.
	 */
	public void testDatePickerInputType() {
		assertSameNames(Arrays.asList(Kind.values()), Kind::inputType, DatePickerState.InputType.values(),
			DatePickerState.InputType::valueOf);
	}

	/**
	 * The shapes of a select field are sent as the schema spells them.
	 *
	 * <p>
	 * The control sends the {@link SelectDisplay#controlShape() shape of a select control} for the
	 * one it is given, so the schema declares these shapes.
	 * </p>
	 */
	public void testDropdownSelectDisplay() {
		List<SelectDisplay> sent =
			Arrays.stream(SelectDisplay.values()).map(SelectDisplay::controlShape).distinct().toList();
		assertSameNames(sent, DropdownSelectState.Display.values(), DropdownSelectState.Display::valueOf);

		for (SelectDisplay display : SelectDisplay.values()) {
			ReactDropdownSelectControl control = new ReactDropdownSelectControl(createContext(),
				new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), true), String::valueOf, null, false, display);
			// The shape opening a list at the field is the one the client assumes, it is not sent.
			assertEquals("Shape of " + display,
				display.controlShape() == SelectDisplay.DROPDOWN ? null : display.controlShape().getExternalName(),
				state(control).get(DropdownSelectState.DISPLAY__PROP));
		}
	}

	/**
	 * The directions the options of a group of radio buttons are laid out in are sent as the schema
	 * spells them.
	 */
	public void testDropdownSelectOrientation() {
		assertSameNames(Orientation.values(), DropdownSelectState.Orientation.values(),
			DropdownSelectState.Orientation::valueOf);
	}

	/**
	 * The kinds of a snackbar message are sent as the schema spells them.
	 */
	public void testSnackbarVariant() {
		assertSameNames(Variant.values(), SnackbarState.Variant.values(), SnackbarState.Variant::valueOf);
	}

	/**
	 * Every key of a text field is declared in {@link TextInputState}.
	 */
	public void testTextInputKeys() {
		ReactTextInputControl control = new ReactTextInputControl(createContext(), new AbstractFieldModel("text"));
		putFieldKeys(control);
		control.setInputType(InputType.URL);
		control.setIcon("css:fas fa-search");
		control.setClearable(true);
		control.setMultiline(3);
		control.setDebounce(Long.valueOf(100));
		control.setSendValueOnBlur(true);

		assertDeclared(state(control), TextInputState.class);
	}

	/**
	 * Every key of a password field is declared in {@link PasswordInputState}.
	 */
	public void testPasswordInputKeys() {
		ReactPasswordInputControl control =
			new ReactPasswordInputControl(createContext(), new AbstractFieldModel("secret"));
		putFieldKeys(control);
		control.setDebounce(Long.valueOf(100));
		control.setClearable(true);

		assertDeclared(state(control), PasswordInputState.class);
	}

	/**
	 * Every key of a number field is declared in {@link NumberInputState}.
	 */
	public void testNumberInputKeys() {
		ReactNumberInputControl control = new ReactNumberInputControl(createContext(),
			new AbstractFieldModel(Double.valueOf(12.5)), NumberFormat.getInstance(Locale.GERMAN));
		putFieldKeys(control);
		control.setClearable(true);

		Map<?, ?> state = state(control);
		assertDeclared(state, NumberInputState.class);
		assertEquals(NumberInputState.InputMode.DECIMAL.protocolName(), state.get(NumberInputState.INPUT_MODE__PROP));
	}

	/**
	 * Every key of a date field is declared in {@link DatePickerState}.
	 */
	public void testDatePickerKeys() {
		ReactDatePickerControl control =
			new ReactDatePickerControl(createContext(), new AbstractFieldModel(new Date()), Kind.DATE_TIME);
		putFieldKeys(control);

		assertDeclared(state(control), DatePickerState.class);
	}

	/**
	 * Every key of a select field and of its options is declared in {@link SelectState}.
	 */
	public void testSelectKeys() {
		ReactSelectFormFieldControl control = new ReactSelectFormFieldControl(createContext(),
			new SimpleSelectFieldModel("b", List.of("a", "b"), false), String::valueOf);
		putFieldKeys(control);

		Map<?, ?> state = state(control);
		assertDeclared(state, SelectState.class);
		assertEachDeclared(state.get(SelectState.OPTIONS__PROP), SelectState.Option.class);
	}

	/**
	 * Every key of a field choosing objects, of its options and of its value is declared in
	 * {@link DropdownSelectState}.
	 */
	public void testDropdownSelectKeys() {
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), true), String::valueOf, null, false,
			SelectDisplay.CHIPS);
		putFieldKeys(control);

		Map<?, ?> state = state(control);
		assertDeclared(state, DropdownSelectState.class);
		assertEachDeclared(state.get(DropdownSelectState.OPTIONS__PROP), DropdownSelectState.Option.class);
		assertEachDeclared(state.get(DropdownSelectState.VALUE__PROP), DropdownSelectState.Option.class);
		assertTrue(state.containsKey(DropdownSelectState.OPTIONS__PROP));
	}

	/**
	 * A group of radio buttons is drawn by its own component, and every key it sends - including the
	 * direction its options are laid out in - is declared in {@link DropdownSelectState}.
	 */
	public void testChoiceGroupKeys() {
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), false), String::valueOf, null, false,
			SelectDisplay.RADIO, Orientation.HORIZONTAL);
		putFieldKeys(control);

		Map<?, ?> state = state(control);
		assertEquals("TLChoiceGroup", control.getReactModule());
		assertDeclared(state, DropdownSelectState.class);
		assertEachDeclared(state.get(DropdownSelectState.OPTIONS__PROP), DropdownSelectState.Option.class);
		assertEquals(DropdownSelectState.Display.RADIO.protocolName(), state.get(DropdownSelectState.DISPLAY__PROP));
		assertEquals(DropdownSelectState.Orientation.HORIZONTAL.protocolName(),
			state.get(DropdownSelectState.ORIENTATION__PROP));
		assertTrue(state.containsKey(DropdownSelectState.EMPTY_OPTION_LABEL__PROP));
	}

	/**
	 * The options of a group of radio buttons stand one below the other unless asked otherwise, and
	 * that default is not sent.
	 */
	public void testChoiceGroupVerticalByDefault() {
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), false), String::valueOf, null, false,
			SelectDisplay.RADIO);

		assertEquals(Orientation.VERTICAL, control.getOrientation());
		assertFalse(state(control).containsKey(DropdownSelectState.ORIENTATION__PROP));
	}

	/**
	 * Chips lay the blocks of grouped options out in the direction asked for, so it is sent for
	 * them; the list opening on demand has no direction and gets none.
	 */
	public void testChipsSendOrientation() {
		ReactDropdownSelectControl chips = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), false), String::valueOf, null, false,
			SelectDisplay.CHIPS, Orientation.HORIZONTAL);
		assertEquals(DropdownSelectState.Orientation.HORIZONTAL.protocolName(),
			state(chips).get(DropdownSelectState.ORIENTATION__PROP));

		ReactDropdownSelectControl dropdown = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), false), String::valueOf, null, false,
			SelectDisplay.DROPDOWN, Orientation.HORIZONTAL);
		assertFalse(state(dropdown).containsKey(DropdownSelectState.ORIENTATION__PROP));
	}

	/**
	 * A list that opens on demand offers an input to filter it by unless asked otherwise; that
	 * default is not sent, and the request for no filter is declared in {@link DropdownSelectState}.
	 */
	public void testDropdownWithoutFilter() {
		ReactDropdownSelectControl control = new ReactDropdownSelectControl(createContext(),
			new SimpleSelectFieldModel(List.of("b"), List.of("a", "b"), false), String::valueOf, null, false);
		assertTrue(control.hasFilter());
		assertFalse(state(control).containsKey(DropdownSelectState.NO_FILTER__PROP));

		control.setFilter(false);
		Map<?, ?> state = state(control);
		assertFalse(control.hasFilter());
		assertDeclared(state, DropdownSelectState.class);
		assertEquals(Boolean.TRUE, state.get(DropdownSelectState.NO_FILTER__PROP));
	}

	/**
	 * Every key of a toggle button is declared in {@link ToggleButtonState}.
	 */
	public void testToggleButtonKeys() {
		assertDeclared(state(toggle()), ToggleButtonState.class);
	}

	/**
	 * Every key of a tab bar and of its tabs is declared in {@link TabBarState}.
	 */
	public void testTabBarKeys() {
		ReactTabBarControl control = new ReactTabBarControl(createContext(), null, List.of(
			new TabDefinition("a", "A", this::toggle, null).withIcon("css:fas fa-home"),
			new TabDefinition("b", "B", this::toggle, null)
				.withBadge(new BadgeDisplay("2", false, BadgeRole.INFO, null))));
		// Creates the content of the active tab.
		control.attach();

		Map<?, ?> state = state(control);
		assertDeclared(state, TabBarState.class);
		assertEachDeclared(state.get(TabBarState.TABS__PROP), TabBarState.Tab.class);
		assertDeclared((Map<?, ?>) ((Map<?, ?>) ((List<?>) state.get(TabBarState.TABS__PROP)).get(1))
			.get(TabBarState.Tab.BADGE__PROP), Badge.class);
		assertChild(state.get(TabBarState.ACTIVE_CONTENT__PROP));
	}

	/**
	 * Every key of an accordion and of its sections is declared in {@link AccordionState}.
	 */
	public void testAccordionKeys() {
		ReactAccordionControl control = new ReactAccordionControl(createContext(), null, List.of(
			new AccordionSection("a", "A", this::toggle).withExpanded(true).withIcon("css:fas fa-home")
				.withActions(toggle()),
			new AccordionSection("b", "B", this::toggle).withHidden(true)), true);
		// Creates the content of the expanded section.
		control.attach();
		control.setHidden(true);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertEquals(properties(AccordionState.class), state.keySet());
		assertEachDeclared(state.get(AccordionState.SECTIONS__PROP), AccordionState.Section.class);
		Map<?, ?> first = (Map<?, ?>) ((List<?>) state.get(AccordionState.SECTIONS__PROP)).get(0);
		Map<?, ?> second = (Map<?, ?>) ((List<?>) state.get(AccordionState.SECTIONS__PROP)).get(1);
		// A hidden section sends neither its header actions nor its content.
		Set<Object> keys = new HashSet<>(first.keySet());
		keys.addAll(second.keySet());
		assertEquals(properties(AccordionState.Section.class), keys);
		assertChild(first.get(AccordionState.Section.ACTIONS__PROP));
		assertChild(first.get(AccordionState.Section.CONTENT__PROP));
	}

	/**
	 * Every key of a window is declared in {@link WindowState}.
	 */
	public void testWindowKeys() {
		ReactContext context = createContext();
		ReactWindowControl control = new ReactWindowControl(context, "Title", DisplayDimension.px(400), () -> {
			// Never closed.
		});
		control.setHeight(DisplayDimension.px(300));
		control.setResizable(true);
		control.setClosable(false);
		control.setChild(toggle());
		control.setToolbar(new ReactToolbarControl(context));
		control.setActions(List.of(toggle()));
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertDeclared(state, WindowState.class);
		assertChild(state.get(WindowState.CHILD__PROP));
		assertChild(state.get(WindowState.TOOLBAR__PROP));
		assertChild(state.get(WindowState.FOOTER__PROP));
	}

	/**
	 * Every key of a dialog is declared in {@link DialogState}.
	 */
	public void testDialogKeys() {
		ReactDialogControl control = new ReactDialogControl(createContext(), true, () -> {
			// Never closed.
		});
		control.setChild(toggle());
		control.open();

		Map<?, ?> state = state(control);
		assertDeclared(state, DialogState.class);
		assertChild(state.get(DialogState.CHILD__PROP));
	}

	/**
	 * Every key of a popover is declared in {@link PopoverState}, and every property of
	 * {@link PopoverState} is put by the control.
	 */
	public void testPopoverKeys() {
		ReactPopoverControl control = new ReactPopoverControl(createContext(), toggle(), this::toggle,
			PopoverState.Placement.TOP_END, PopoverState.Mode.HOVER);
		control.open();
		control.setLabel("Label");
		control.setIcon(ThemeImage.cssIcon("fas fa-home"));
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertEquals(properties(PopoverState.class), state.keySet());
		assertChild(state.get(PopoverState.TRIGGER__PROP));
		assertChild(state.get(PopoverState.CONTENT__PROP));
		assertEquals("top-end", state.get(PopoverState.PLACEMENT__PROP));
		assertEquals("hover", state.get(PopoverState.MODE__PROP));
	}

	/**
	 * A popover whose trigger button shows label and icon puts no trigger content, and declares
	 * every key it puts.
	 */
	public void testPopoverLabelIconKeys() {
		ReactPopoverControl control = new ReactPopoverControl(createContext(), this::toggle,
			PopoverState.Placement.BOTTOM_START, PopoverState.Mode.CLICK);
		control.setLabel("Label");
		control.setIcon(ThemeImage.cssIcon("fas fa-home"));

		Map<?, ?> state = state(control);
		assertDeclared(state, PopoverState.class);
		assertFalse(state.containsKey(PopoverState.TRIGGER__PROP));
		assertEquals("Label", state.get(PopoverState.LABEL__PROP));
		assertEquals("css:fas fa-home", state.get(PopoverState.ICON__PROP));
	}

	/**
	 * Every key of a menu and of its entries is declared in {@link MenuState}.
	 */
	public void testMenuKeys() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.header("Header"),
			MenuEntry.item("a", "A", "css:fas fa-home", ExecutableState.NOT_EXEC_DISABLED, "css", true, ButtonTone.DANGER),
			MenuEntry.item("t", "T", null, ExecutableState.EXECUTABLE, null, true, true, ButtonTone.DEFAULT),
			MenuEntry.item("u", "Upload").withFileChooser(FileChooserDisplay.of(".pdf", true))
				.withCommandId(COMMAND_ID),
			MenuEntry.separator()),
			id -> {}, () -> {
				// Never closed.
			});
		control.open(3, 4);

		Map<?, ?> state = state(control);
		assertDeclared(state, MenuState.class);
		assertEachDeclared(state.get(MenuState.ITEMS__PROP), MenuState.Entry.class);
		assertEquals(List.of("header", "item", "item", "item", "separator"),
			((List<?>) state.get(MenuState.ITEMS__PROP)).stream()
				.map(entry -> ((Map<?, ?>) entry).get(MenuState.Entry.TYPE__PROP)).toList());
	}

	/**
	 * A page row sends its title, icon and value, the entries on the page name it; an entry of the first
	 * level sends no {@code page}.
	 */
	public void testMenuPages() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.page("page:0", "Theme", "css:bi bi-palette", "Dark"),
			MenuEntry.item("0:0", "Dark").onPage("page:0"),
			MenuEntry.item("1:0", "About")),
			id -> {}, () -> {
				// Never closed.
			});

		Map<?, ?> state = state(control);
		assertEachDeclared(state.get(MenuState.ITEMS__PROP), MenuState.Entry.class);
		List<?> items = (List<?>) state.get(MenuState.ITEMS__PROP);
		Map<?, ?> page = (Map<?, ?>) items.get(0);
		assertEquals("page", page.get(MenuState.Entry.TYPE__PROP));
		assertEquals("Theme", page.get(MenuState.Entry.LABEL__PROP));
		assertEquals("css:bi bi-palette", page.get(MenuState.Entry.ICON__PROP));
		assertEquals("Dark", page.get(MenuState.Entry.VALUE__PROP));
		assertFalse(page.containsKey(MenuState.Entry.PAGE__PROP));
		assertEquals("page:0", ((Map<?, ?>) items.get(1)).get(MenuState.Entry.PAGE__PROP));
		assertFalse(((Map<?, ?>) items.get(2)).containsKey(MenuState.Entry.PAGE__PROP));
	}

	/**
	 * The head of a menu sends name and login name; the login name is left out where it is the
	 * name, and an identity has no ID.
	 */
	public void testMenuEntryIdentity() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.identity("Giulia Ferrante", "gferrante"),
			MenuEntry.identity("root", "root"),
			MenuEntry.identity("anna", null)),
			id -> {}, () -> {
				// Never closed.
			});

		List<?> items = (List<?>) state(control).get(MenuState.ITEMS__PROP);
		assertEachDeclared(items, MenuState.Entry.class);
		Map<?, ?> named = (Map<?, ?>) items.get(0);
		assertEquals("identity", named.get(MenuState.Entry.TYPE__PROP));
		assertEquals("Giulia Ferrante", named.get(MenuState.Entry.LABEL__PROP));
		assertEquals("gferrante", named.get(MenuState.Entry.VALUE__PROP));
		assertFalse(named.containsKey(MenuState.Entry.ID__PROP));
		assertFalse(((Map<?, ?>) items.get(1)).containsKey(MenuState.Entry.VALUE__PROP));
		assertFalse(((Map<?, ?>) items.get(2)).containsKey(MenuState.Entry.VALUE__PROP));
	}

	/**
	 * An entry with a description sends it; the dark one only where it differs, an entry without
	 * one sends none.
	 */
	public void testMenuEntryDescription() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.item("a", "System").withDescription("Follows the system - Light", "Follows the system - Dark"),
			MenuEntry.item("b", "Same").withDescription("Same", "Same"),
			MenuEntry.item("c", "Edit")),
			id -> {}, () -> {
				// Never closed.
			});

		List<?> items = (List<?>) state(control).get(MenuState.ITEMS__PROP);
		assertEachDeclared(items, MenuState.Entry.class);
		Map<?, ?> system = (Map<?, ?>) items.get(0);
		assertEquals("Follows the system - Light", system.get(MenuState.Entry.DESCRIPTION__PROP));
		assertEquals("Follows the system - Dark", system.get(MenuState.Entry.DESCRIPTION_DARK__PROP));
		Map<?, ?> same = (Map<?, ?>) items.get(1);
		assertEquals("Same", same.get(MenuState.Entry.DESCRIPTION__PROP));
		assertFalse(same.containsKey(MenuState.Entry.DESCRIPTION_DARK__PROP));
		assertFalse(((Map<?, ?>) items.get(2)).containsKey(MenuState.Entry.DESCRIPTION__PROP));
	}

	/**
	 * A destructive entry says so; an ordinary one sends no tone, since an absent tone means the
	 * default.
	 */
	public void testMenuEntryTone() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.item("a", "Delete", null, ExecutableState.EXECUTABLE, null, false, ButtonTone.DANGER),
			MenuEntry.item("b", "Edit", null, ExecutableState.EXECUTABLE, null, false)),
			id -> {}, () -> {
				// Never closed.
			});

		List<?> items = (List<?>) state(control).get(MenuState.ITEMS__PROP);
		assertEquals(ButtonTone.DANGER.getExternalName(), ((Map<?, ?>) items.get(0)).get(MenuState.Entry.TONE__PROP));
		assertFalse(((Map<?, ?>) items.get(1)).containsKey(MenuState.Entry.TONE__PROP));
	}

	/**
	 * A toggle entry sends {@code toggle} together with its position; an ordinary one sends no
	 * {@code toggle}, since an absent flag means an ordinary item.
	 */
	public void testMenuEntryToggle() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.item("a", "Striped", null, ExecutableState.EXECUTABLE, null, true, true, ButtonTone.DEFAULT),
			MenuEntry.item("b", "Edit", null, ExecutableState.EXECUTABLE, null, true)),
			id -> {}, () -> {
				// Never closed.
			});

		List<?> items = (List<?>) state(control).get(MenuState.ITEMS__PROP);
		Map<?, ?> toggle = (Map<?, ?>) items.get(0);
		assertEquals(Boolean.TRUE, toggle.get(MenuState.Entry.TOGGLE__PROP));
		assertEquals(Boolean.TRUE, toggle.get(MenuState.Entry.ACTIVE__PROP));
		assertFalse(((Map<?, ?>) items.get(1)).containsKey(MenuState.Entry.TOGGLE__PROP));
	}

	/**
	 * An entry with a tooltip sends it - for a disabled entry the reason it cannot be selected -,
	 * an entry without one sends none.
	 */
	public void testMenuEntryTooltip() {
		ReactMenuControl control = new ReactMenuControl(createContext(), null, List.of(
			MenuEntry.item("a", "Delete", null, ExecutableState.NOT_EXEC_DISABLED, null, false, ButtonTone.DANGER,
				"Not deleted here."),
			MenuEntry.item("b", "Edit", null, ExecutableState.EXECUTABLE, null, false)),
			id -> {}, () -> {
				// Never closed.
			});

		List<?> items = (List<?>) state(control).get(MenuState.ITEMS__PROP);
		assertEachDeclared(items, MenuState.Entry.class);
		assertEquals("Not deleted here.", ((Map<?, ?>) items.get(0)).get(MenuState.Entry.TOOLTIP__PROP));
		assertFalse(((Map<?, ?>) items.get(1)).containsKey(MenuState.Entry.TOOLTIP__PROP));
	}

	/**
	 * A menu entry without a tone is rejected at construction.
	 */
	public void testMenuEntryRequiresTone() {
		try {
			new MenuEntry(MenuState.EntryType.ITEM, "a", "Delete", null, ExecutableState.EXECUTABLE, null, false,
				false, null);
			fail("A null tone must be rejected.");
		} catch (NullPointerException ex) {
			// Expected.
		}
	}

	/**
	 * Every key of a snackbar is declared in {@link SnackbarState}.
	 */
	public void testSnackbarKeys() {
		ReactSnackbarControl control = new ReactSnackbarControl(createContext(), "Saved.", Variant.SUCCESS, () -> {
			// Nothing to do.
		});
		control.show();

		assertDeclared(state(control), SnackbarState.class);
	}

	/**
	 * Every key of an alert and of its actions is declared in {@link AlertState}.
	 */
	public void testAlertKeys() {
		ReactAlertControl control = new ReactAlertControl(createContext());
		control.show(Variant.WARNING, "Title", "Message");
		control.setClosable(true);
		control.setActions(List.of(toggle()));
		control.setCssClass("css");
		control.requestFocus();

		Map<?, ?> state = state(control);
		assertDeclared(state, AlertState.class);
		assertEquals(properties(AlertState.class), state.keySet());
		for (Object action : (List<?>) state.get(AlertState.ACTIONS__PROP)) {
			assertChild(action);
		}
	}

	/**
	 * Every key of the frame around a form field is declared in {@link FormFieldState}, and every
	 * property of {@link FormFieldState} is put by some setter of the control.
	 */
	public void testFormFieldKeys() {
		ReactContext context = createContext();
		ReactFormFieldChromeControl control = new ReactFormFieldChromeControl(context, "Label", true, true,
			"Error", "Help", LabelPosition.TOP, true, true,
			new ReactTextInputControl(context, new AbstractFieldModel("text")));
		control.setWarnings(List.of("Warning"));
		control.setTooltip("<p>Tooltip</p>", null);
		control.setTooltipText("Tooltip");
		control.setHidden(false);
		control.requestFocus();
		control.setInputDiscardable(true);
		control.setCssClass("css");
		control.setResetAction(() -> {
			// Nothing to reset.
		});

		Map<?, ?> state = state(control);
		assertDeclared(state, FormFieldState.class);
		assertEquals(properties(FormFieldState.class), state.keySet());
		assertChild(state.get(FormFieldState.FIELD__PROP));
		assertEquals(FormFieldState.LabelPosition.TOP.protocolName(), state.get(FormFieldState.LABEL_POSITION__PROP));
	}

	/**
	 * The label positions are sent as the schema spells them.
	 */
	public void testFormFieldLabelPosition() {
		assertSameNames(LabelPosition.values(), FormFieldState.LabelPosition.values(),
			FormFieldState.LabelPosition::valueOf);
	}

	/**
	 * Every key of a text is declared in {@link TextState}, and every property of
	 * {@link TextState} is put by some setter of the control.
	 */
	public void testTextKeys() {
		ReactTextControl control = new ReactTextControl(createContext(), "Text", "css");
		control.setText("Text", "error");
		control.setOverflow(TextOverflow.ELLIPSIS);
		control.setVariant(TextVariant.HEADING_SM);
		control.setTone(TextTone.SECONDARY);
		control.setAppearance(TextAppearance.PILL);
		control.setMarkInvisible(true);
		control.setRole("alert");
		control.setTooltip("<p>Tooltip</p>", null, false);
		control.setHidden(false);
		control.requestFocus();

		Map<?, ?> state = state(control);
		assertDeclared(state, TextState.class);
		assertEquals(properties(TextState.class), state.keySet());
	}

	/**
	 * The overflow modes of a text are sent as the schema spells them.
	 */
	public void testTextOverflow() {
		assertSameNames(TextOverflow.values(), TextState.Overflow.values(), TextState.Overflow::valueOf);
	}

	/**
	 * The typographic roles of a text are sent as the schema spells them.
	 */
	public void testTextVariant() {
		assertSameNames(TextVariant.values(), TextState.Variant.values(), TextState.Variant::valueOf);
	}

	/**
	 * The color roles of a text are sent as the schema spells them.
	 */
	public void testTextTone() {
		assertSameNames(TextTone.values(), TextState.Tone.values(), TextState.Tone::valueOf);
	}

	/**
	 * The shapes of a text are sent as the schema spells them.
	 */
	public void testTextAppearance() {
		assertSameNames(TextAppearance.values(), TextState.Appearance.values(), TextState.Appearance::valueOf);
	}

	/**
	 * Every key of a link is declared in {@link LinkState}, and every property of
	 * {@link LinkState} is put by some setter of the control.
	 */
	public void testLinkKeys() {
		ReactLinkControl control = new ReactLinkControl(createContext(), "Text", "info@top-logic.com");
		control.setLink("Text", "info@top-logic.com", "Tooltip");
		control.setKind(LinkKind.EMAIL);
		control.setNewWindow(false);
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertDeclared(state, LinkState.class);
		assertEquals(properties(LinkState.class), state.keySet());
	}

	/**
	 * The kinds of the address of a link are sent as the schema spells them.
	 */
	public void testLinkKind() {
		assertSameNames(LinkKind.values(), LinkState.Kind.values(), LinkState.Kind::valueOf);
	}

	/**
	 * Every key of an app bar is declared in {@link AppBarState}, and every property of
	 * {@link AppBarState} is put by the control.
	 */
	public void testAppBarKeys() {
		ReactContext context = createContext();
		ReactAppBarControl control = new ReactAppBarControl(context, "Title", AppBarVariant.ELEVATED, toggle(),
			new ReactToolbarControl(context), List.of(toggle()), toggle());
		control.setTitle("Other title");
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertDeclared(state, AppBarState.class);
		assertEquals(properties(AppBarState.class), state.keySet());
		assertChild(state.get(AppBarState.LEADING__PROP));
		assertChild(state.get(AppBarState.ACTIONS__PROP));
		assertChild(state.get(AppBarState.TRAILING__PROP));
		for (Object child : (List<?>) state.get(AppBarState.CHILDREN__PROP)) {
			assertChild(child);
		}
	}

	/**
	 * The variants of an app bar are sent as the schema spells them.
	 */
	public void testAppBarVariant() {
		assertSameNames(AppBarVariant.values(), AppBarState.Variant.values(), AppBarState.Variant::valueOf);
	}

	/**
	 * Every key of a breadcrumb and of its items is declared in {@link BreadcrumbState}.
	 */
	public void testBreadcrumbKeys() {
		ReactBreadcrumbControl control = new ReactBreadcrumbControl(createContext(),
			List.of(new BreadcrumbEntry("a", "A"), new BreadcrumbEntry("b", "B")), id -> {
				// Not navigated.
			});
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertDeclared(state, BreadcrumbState.class);
		assertEquals(properties(BreadcrumbState.class), state.keySet());
		assertEachDeclared(state.get(BreadcrumbState.ITEMS__PROP), BreadcrumbState.Item.class);
	}

	/**
	 * Every key of a progress bar is declared in {@link ProgressState}, and every property of
	 * {@link ProgressState} is put by the control.
	 */
	public void testProgressKeys() {
		ReactProgressControl control = new ReactProgressControl(createContext(), null, null);
		control.setProgress(Double.valueOf(0.5), "1 / 2");
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");

		Map<?, ?> state = state(control);
		assertDeclared(state, ProgressState.class);
		assertEquals(properties(ProgressState.class), state.keySet());
	}

	/**
	 * Every key of a slider is declared in {@link SliderState}.
	 */
	public void testSliderKeys() {
		ReactSliderControl control = new ReactSliderControl(createContext(),
			new AbstractFieldModel(Double.valueOf(5)), NumberFormat.getInstance(Locale.GERMAN),
			new SliderRange(0.0, 10.0, 0.5, null));
		putFieldKeys(control);
		control.setDebounce(Long.valueOf(100));
		control.setFallbackValue(Double.valueOf(4));

		Map<?, ?> state = state(control);
		assertDeclared(state, SliderState.class);
		assertTrue(state.containsKey(SliderState.MIN__PROP));
		assertTrue(state.containsKey(SliderState.MAX__PROP));
		assertTrue(state.containsKey(SliderState.STEP__PROP));
		assertTrue(state.containsKey(SliderState.VALUE_LABEL__PROP));
		assertTrue(state.containsKey(SliderState.DEBOUNCE_MS__PROP));
		assertTrue(state.containsKey(SliderState.FALLBACK_VALUE__PROP));
	}

	private ReactToggleButtonControl toggle() {
		return new ReactToggleButtonControl(createContext(), "Toggle", true, (context, active) -> !active);
	}

	/** Puts the keys a field offers setters for. */
	private static void putFieldKeys(ReactFormFieldControl control) {
		control.setPlaceholder("placeholder");
		control.setSubmitListener(value -> {});
		control.setHidden(false);
		control.requestFocus();
		control.setCssClass("css");
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private static void assertDeclared(Map<?, ?> state, Class<?> message) {
		Set<Object> undeclared = new HashSet<>(state.keySet());
		undeclared.removeAll(properties(message));
		assertEquals("Keys not declared in " + message.getSimpleName() + ".", Set.of(), undeclared);
	}

	private static void assertEachDeclared(Object list, Class<?> message) {
		assertTrue("A list of " + message.getSimpleName() + ": " + list, list instanceof List<?>);
		assertFalse("Nothing to check in an empty list.", ((List<?>) list).isEmpty());
		for (Object entry : (List<?>) list) {
			assertDeclared((Map<?, ?>) entry, message);
		}
	}

	private static void assertChild(Object child) {
		assertTrue("A child control: " + child, child instanceof Map<?, ?>);
		assertDeclared((Map<?, ?>) child, ChildControl.class);
	}

	private static <E extends Enum<E> & ExternallyNamed, P extends Enum<P> & ProtocolEnum> void assertSameNames(
			E[] javaValues, P[] protocolValues, Function<String, P> byName) {
		assertSameNames(Arrays.asList(javaValues), protocolValues, byName);
	}

	private static <E extends Enum<E> & ExternallyNamed, P extends Enum<P> & ProtocolEnum> void assertSameNames(
			List<E> javaValues, P[] protocolValues, Function<String, P> byName) {
		assertSameNames(javaValues, ExternallyNamed::getExternalName, protocolValues, byName);
	}

	private static <E extends Enum<E>, P extends Enum<P> & ProtocolEnum> void assertSameNames(List<E> javaValues,
			Function<? super E, String> externalName, P[] protocolValues, Function<String, P> byName) {
		Set<String> javaNames = new HashSet<>();
		for (E value : javaValues) {
			javaNames.add(externalName.apply(value));
			P protocolValue = byName.apply(value.name());
			assertEquals("External name of " + value, protocolValue.protocolName(), externalName.apply(value));
		}
		Set<String> protocolNames = new HashSet<>();
		for (P value : protocolValues) {
			protocolNames.add(value.protocolName());
		}
		assertEquals("The schema declares the values of the Java enumeration, no more and no fewer.", javaNames,
			protocolNames);
	}

	/**
	 * The names of the properties declared by the given state message, including the inherited ones.
	 */
	private static Set<String> properties(Class<?> message) {
		Set<String> result = new HashSet<>();
		for (Field field : message.getFields()) {
			if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("__PROP")) {
				try {
					result.add((String) field.get(null));
				} catch (IllegalAccessException ex) {
					throw new AssertionError(ex);
				}
			}
		}
		return result;
	}

	/**
	 * The suite of tests.
	 *
	 * <p>
	 * Several controls ask {@link Resources} for labels and {@link ThemeFactory} for icons, which the
	 * services of the setup provide.
	 * </p>
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestControlStateSchema.class), ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
