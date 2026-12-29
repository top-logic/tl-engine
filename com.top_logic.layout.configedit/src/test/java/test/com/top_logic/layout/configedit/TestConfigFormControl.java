/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.script.MethodReference;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.constraint.annotation.Comparision;
import com.top_logic.basic.config.constraint.annotation.ComparisonDependency;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigFormControl;
import com.top_logic.layout.configedit.ConfigListEditorControl;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.FieldDisplay;
import com.top_logic.layout.configedit.I18NConstants;
import com.top_logic.layout.configedit.PolymorphicItemControl;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ControlState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests for {@link ConfigFormControl}.
 */
public class TestConfigFormControl extends TestCase {

	/** A simple configuration with a single value property, for the happy-path tests. */
	public interface TestConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);
	}

	/** A configuration with a boolean property, drawn as a checkbox. */
	public interface FlagConfig extends ConfigurationItem {

		/** Property name for {@link #isEnabled()}. */
		String ENABLED = "enabled";

		@Name(ENABLED)
		boolean isEnabled();
	}

	/** A configuration with a mandatory property, for the refused-Apply tests. */
	public interface MandatoryConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);
	}

	/**
	 * A configuration with a warning-level constraint next to a mandatory property - the shape that
	 * tells a warning shown apart from a warning that refuses, and lets a refusal be provoked while
	 * a warning stands.
	 */
	public interface WarningConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getAmount()}. */
		String AMOUNT = "amount";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(AMOUNT)
		@Constraint(value = Positive.class, asWarning = true)
		int getAmount();

		/** @see #getAmount() */
		void setAmount(int value);
	}

	/**
	 * A configuration whose only mandatory property is {@link Hidden @Hidden}, so the editor builds
	 * no field for it and the violation it produces has nowhere to be shown.
	 */
	public interface HiddenMandatoryConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getSecret()}. */
		String SECRET = "secret";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(SECRET)
		@Mandatory
		@Hidden
		String getSecret();

		/** @see #getSecret() */
		void setSecret(String value);
	}

	/**
	 * A configuration with a property whose format can reject what is typed into it, next to a
	 * plain one - the shape that tells "Apply carried the edit over" apart from "Apply refused".
	 */
	public interface FormatConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getTimeout()}. */
		String TIMEOUT = "timeout";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(TIMEOUT)
		@Format(MillisFormat.class)
		@LongDefault(0L)
		long getTimeout();

		/** @see #getTimeout() */
		void setTimeout(long value);
	}

	/** A single unkeyed entry of {@link CollectionConfig#getItems()}. */
	public interface ListEntry extends ConfigurationItem {

		/** Property name for {@link #getTitle()}. */
		String TITLE = "title";

		@Name(TITLE)
		String getTitle();

		/** @see #getTitle() */
		void setTitle(String value);
	}

	/**
	 * A configuration with a <em>keyed</em> LIST property. Only a keyed collection has pending
	 * entries: its "+" cannot insert straight away, because the collection is indexed by a property
	 * of its entries and a fresh entry's key is empty, so the entry waits until it is confirmed.
	 */
	public interface KeyedCollectionConfig extends ConfigurationItem {

		/** Property name for {@link #getEntries()}. */
		String ENTRIES = "entries";

		@Name(ENTRIES)
		@Key(ListEntry.TITLE)
		java.util.List<ListEntry> getEntries();
	}

	/**
	 * A configuration with a value property and an unkeyed LIST property, for the read-only-view-
	 * mode tests: view mode must not offer the LIST's own add/remove/reorder actions any more than
	 * it lets a plain field accept input.
	 */
	public interface CollectionConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(ITEMS)
		java.util.List<ListEntry> getItems();
	}

	/**
	 * A configuration with a monomorphic ITEM property that always has a value, so the editor
	 * builds a nested editor for it - the propagation path {@code createNestedEditor} takes.
	 */
	public interface NestedConfig extends ConfigurationItem {

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		@Name(INNER)
		@ItemDefault
		ListEntry getInner();
	}

	/** The item {@link CrossRefConfig}'s constraint reaches into. */
	public interface LimitConfig extends ConfigurationItem {

		/** Property name for {@link #getMax()}. */
		String MAX = "max";

		@Name(MAX)
		int getMax();

		/** @see #getMax() */
		void setMax(int value);
	}

	/**
	 * A configuration whose constraint flags two fields at once, in two different items - the shape
	 * in which fixing one end has to be enough, since the other end's error was never the user's to
	 * clear.
	 */
	public interface CrossRefConfig extends ConfigurationItem {

		/** Property name for {@link #getLimit()}. */
		String LIMIT = "limit";

		/** Property name for {@link #getAmount()}. */
		String AMOUNT = "amount";

		@Name(LIMIT)
		@ItemDefault
		LimitConfig getLimit();

		@Name(AMOUNT)
		@ComparisonDependency(comparison = Comparision.SMALLER_OR_EQUAL, other = @Ref({ LIMIT, LimitConfig.MAX }))
		int getAmount();

		/** @see #getAmount() */
		void setAmount(int value);
	}

	/**
	 * A {@link CrossRefConfig} that also refuses Apply for a reason no field can show, so the form
	 * stays open across several attempts and what the fields carry between them can be observed.
	 */
	public interface CrossRefWithHiddenConfig extends CrossRefConfig {

		/** Property name for {@link #getSecret()}. */
		String SECRET = "secret";

		@Name(SECRET)
		@Mandatory
		@Hidden
		String getSecret();
	}

	/** An entry whose own property can reject what is typed into it. */
	public interface FormatEntry extends ConfigurationItem {

		/** Property name for {@link #getTimeout()}. */
		String TIMEOUT = "timeout";

		@Name(TIMEOUT)
		@Format(MillisFormat.class)
		@LongDefault(0L)
		long getTimeout();

		/** @see #getTimeout() */
		void setTimeout(long value);
	}

	/** A configuration holding {@link FormatEntry}s, for the removed-entry tests. */
	public interface FormatEntriesConfig extends ConfigurationItem {

		/** Property name for {@link #getEntries()}. */
		String ENTRIES = "entries";

		@Name(ENTRIES)
		java.util.List<FormatEntry> getEntries();
	}

	/** A functional interface, implemented by a Java class or by a static method. */
	public interface Check {

		/** Whether the given value is accepted. */
		boolean accept(Object value);
	}

	/** {@link Check} implemented by a Java class. */
	public static class AcceptAll implements Check {
		@Override
		public boolean accept(Object value) {
			return true;
		}
	}

	/** {@link Check} implemented by a static method. */
	public static boolean acceptNone(Object value) {
		return false;
	}

	/** Reference to {@link #acceptNone(Object)}. */
	private static final String ACCEPT_NONE =
		TestConfigFormControl.class.getName() + MethodReference.SEPARATOR + "acceptNone";

	/**
	 * An entry of {@link CheckEntriesConfig#getEntries()} with a {@link Check}.
	 *
	 * <p>
	 * Not a specialization of {@link ListEntry}: that would make the entries of a collection of
	 * {@link ListEntry} polymorphic, and their add button a choice.
	 * </p>
	 */
	public interface CheckEntry extends ConfigurationItem {

		/** Property name for {@link #getTitle()}. */
		String TITLE = ListEntry.TITLE;

		@Name(TITLE)
		String getTitle();

		/** Property name for {@link #getCheck()}. */
		String CHECK = "check";

		@Name(CHECK)
		PolymorphicConfiguration<? extends Check> getCheck();
	}

	/** A keyed collection, whose entries are pending until confirmed, with a {@link Check} each. */
	public interface CheckEntriesConfig extends ConfigurationItem {

		/** Property name for {@link #getEntries()}. */
		String ENTRIES = "entries";

		@Name(ENTRIES)
		@Key(CheckEntry.TITLE)
		java.util.List<CheckEntry> getEntries();
	}

	/** Marker interface for the polymorphic handler implementations, for the polymorphic tests. */
	public interface Handler {
		// Marker interface.
	}

	/** Base polymorphic configuration for {@link Handler}. */
	public interface HandlerConfig extends PolymorphicConfiguration<Handler> {
		// Nothing beyond the base - only the concrete type matters for these tests.
	}

	/** Concrete handler config A. */
	public interface HandlerAConfig extends HandlerConfig {
		// Nothing beyond the base.
	}

	/**
	 * Concrete handler config B - a second implementation, so
	 * {@link com.top_logic.layout.configedit.PolymorphicOptions.Choices#options()} has more than
	 * one entry and the options are offered for choice (a single option is created directly).
	 */
	public interface HandlerBConfig extends HandlerConfig {
		// Nothing beyond the base.
	}

	/** Concrete {@link Handler} implementation selected through {@link HandlerAConfig}. */
	public static class HandlerA implements Handler {
		/** Creates a {@link HandlerA} from configuration. */
		public HandlerA(InstantiationContext context, HandlerAConfig config) {
			// Nothing to do.
		}
	}

	/** Concrete {@link Handler} implementation selected through {@link HandlerBConfig}. */
	public static class HandlerB implements Handler {
		/** Creates a {@link HandlerB} from configuration. */
		public HandlerB(InstantiationContext context, HandlerBConfig config) {
			// Nothing to do.
		}
	}

	/**
	 * A configuration with a single polymorphic ITEM property, for the view-mode tests of
	 * {@link PolymorphicItemControl}.
	 */
	public interface PolyConfig extends ConfigurationItem {

		/** Property name for {@link #getHandler()}. */
		String HANDLER = "handler";

		@Name(HANDLER)
		HandlerConfig getHandler();

		/** @see #getHandler() */
		void setHandler(HandlerConfig value);
	}

	/**
	 * A configuration with a LIST of polymorphic entries, for the view-mode tests of
	 * {@link ConfigListEditorControl} - a different code path from {@link PolyConfig}'s.
	 */
	public interface PolyListConfig extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		java.util.List<HandlerConfig> getItems();
	}

	/**
	 * The very {@link ConfigFormControl} under test - a plain subclass, in the manner of the
	 * {@code Testable*} classes the sibling test suites in this package declare, reaching the one
	 * protected member {@link ConfigFormControl} does not expose itself: its child list.
	 */
	static class TestableConfigFormControl extends ConfigFormControl {

		TestableConfigFormControl(ReactContext context, ConfigurationItem config, boolean withEditMode) {
			super(context, config, withEditMode);
		}

		TestableConfigFormControl(ReactContext context, ConfigurationItem config, Commands commands) {
			super(context, config, commands);
		}

		TestableConfigFormControl(ReactContext context, ConfigurationItem config, Commands commands,
				EditAction onSave, EditAction onCancel) {
			super(context, config, commands, onSave, onCancel);
		}

		/**
		 * The control's own direct children, so a test can reach the form-level message line
		 * without having to tell it apart from the group headers nested deeper in the editor -
		 * those are {@link com.top_logic.layout.react.control.common.ReactTextControl}s too.
		 */
		java.util.List<ReactControl> children() {
			return getChildren();
		}
	}

	private ReactContext createTestContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The button label {@link ConfigFormControl} actually renders for the given
	 * {@link I18NConstants} key, resolved through {@link Resources} the same way the control
	 * itself resolves it - rather than a hardcoded literal, which would only match by accident of
	 * the JVM's {@link java.util.Locale#getDefault() default locale}.
	 */
	private String label(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/**
	 * Simulates clicking the given button and returns the command's {@link TopLogicException}.
	 */
	private TopLogicException click(ReactButtonControl button) {
		return CommandFailures.outcome(() -> button.executeCommand("click", Map.of()));
	}

	/**
	 * Finds the {@link ReactButtonControl} carrying the given label anywhere under the given
	 * control, or {@code null} if none is currently rendered.
	 *
	 * <p>
	 * Reached through {@link ReactControl#displayedChildren()} and
	 * {@link ReactControl#scriptingScalarState()} - the same headless projection
	 * {@code TestConfigEditorControl#findHeaderButton} uses - walked recursively since a button
	 * here may sit several levels below the {@link ConfigFormControl} itself (e.g. inside the
	 * nested {@link com.top_logic.layout.configedit.ConfigEditorControl}'s own groups, for a
	 * property named the same as a button - not the case in these fixtures, but nothing here
	 * assumes otherwise).
	 * </p>
	 */
	private ReactButtonControl findButton(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button
			&& label.equals(button.scriptingScalarState().get("label"))) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findButton(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Finds the {@link ConfigListEditorControl}'s "+" add button
	 * anywhere under the given control, or {@code null} if none is currently rendered - the marker
	 * of "currently rendered" a view-mode form must not offer.
	 *
	 * <p>
	 * Identified by the literal {@code "+ "} prefix {@code ConfigListEditorControl#rebuild}
	 * hardcodes ahead of the property's own (locale-dependent) label, or for the button in the
	 * header of the collection's group - see {@link ConfigListEditorControl#headerAddButton()} - by
	 * the text around the collection's label in {@link I18NConstants#ADD_ENTRY__COLLECTION}, rather
	 * than by the full label text - the same reason {@link #label(ResKey)} exists for the mode buttons: matching the
	 * translated property label here would tie this test to whatever the JVM's default locale
	 * happens to resolve it to.
	 * </p>
	 */
	/**
	 * Whether the given text is the label {@link I18NConstants#ADD_ENTRY__COLLECTION} gives, for
	 * whatever collection.
	 */
	private boolean isAddEntryLabel(String text) {
		String marker = "\u0000";
		String[] around = label(I18NConstants.ADD_ENTRY__COLLECTION.fill(marker)).split(marker, -1);
		return around.length == 2 && text.startsWith(around[0]) && text.endsWith(around[1]);
	}

	private ReactButtonControl findAddButton(ReactControl control) {
		if (control instanceof ReactButtonControl button) {
			Object label = button.scriptingScalarState().get("label");
			if (label instanceof String text && (text.startsWith("+ ") || isAddEntryLabel(text))) {
				return button;
			}
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findAddButton(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Finds the {@link FieldModel} of the field bound to the given property, walking the same
	 * {@link ReactControl#displayedChildren()} projection {@link #findButton(ReactControl, String)}
	 * uses down to the {@link ConfigFieldModel} the field control's {@link ReactControl#getModel()}
	 * carries - the way {@code TestConfigEditorControl#countKeyFields} reaches a field model too.
	 */
	/**
	 * The key field of the entry pending in a {@link KeyedCollectionConfig}: the last
	 * {@link ListEntry#TITLE} field, since pending entries are rendered after the committed ones.
	 */
	private ConfigFieldModel pendingKeyField(ReactControl control) {
		List<ConfigFieldModel> found = new ArrayList<>();
		collectFields(control, ListEntry.TITLE, found);
		assertFalse("No key field rendered.", found.isEmpty());
		return found.get(found.size() - 1);
	}

	private void collectFields(ReactControl control, String propertyName, List<ConfigFieldModel> found) {
		if (control.getModel() instanceof ConfigFieldModel fieldModel
			&& propertyName.equals(fieldModel.getProperty().getPropertyName())) {
			found.add(fieldModel);
		}
		for (ReactControl child : control.displayedChildren()) {
			collectFields(child, propertyName, found);
		}
	}

	private FieldModel fieldOf(ReactControl control, String propertyName) {
		if (control.getModel() instanceof ConfigFieldModel fieldModel
			&& propertyName.equals(fieldModel.getProperty().getPropertyName())) {
			return fieldModel;
		}
		for (ReactControl child : control.displayedChildren()) {
			FieldModel found = fieldOf(child, propertyName);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Finds the button offering the options of a polymorphic value to create anywhere under the
	 * given control, or {@code null} if none is currently rendered - found by its
	 * {@link ReactControl#scriptingName()}, which unlike its label does not depend on the language.
	 */
	private ReactDropdownSelectControl findChooseButton(ReactControl control) {
		if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(control.scriptingName())) {
			return (ReactDropdownSelectControl) control;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactDropdownSelectControl found = findChooseButton(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * The text of the first field displaying the type of a polymorphic value anywhere under the
	 * given control, or {@code null} if none is currently rendered.
	 */
	private String findTypeDisplay(ReactControl control) {
		if (ConfigTypeChoice.TYPE_DISPLAY_NAME.equals(control.scriptingName())) {
			for (ReactControl field : control.displayedChildren()) {
				return (String) field.scriptingScalarState().get("text");
			}
		}
		for (ReactControl child : control.displayedChildren()) {
			String found = findTypeDisplay(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Picks the given option in the given button, as the client does: it opens the list and sends
	 * the id of the option as the new value.
	 */
	private static void pick(ReactDropdownSelectControl chooser, Object option) {
		assertNotNull("A choice must be offered.", chooser);
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());
		String id = chooser.objectIdentities().idOf(option);
		assertNotNull("The option must be offered: " + option, id);
		chooser.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(id)));
	}

	/**
	 * Presses Apply and returns the message it refused with, or {@code null} if it went through.
	 *
	 * <p>
	 * A refusal is thrown as {@link TopLogicException}, which is what the React servlet turns into
	 * the application's own error display - the same route every other command takes.
	 * </p>
	 */
	private ResKey applyRefusal(TestableConfigFormControl form) {
		TopLogicException result = applyResult(form);
		if (result == null) {
			return null;
		}
		ResKey title = result.getErrorKey();
		assertNotNull("A refusal must carry a title: that is the snackbar's headline, and without "
			+ "one the user reads only a generic 'the command failed'.", title);
		return title;
	}

	/**
	 * The message of a refused Apply is taken back as soon as the user has corrected the form, not
	 * only when the next Apply goes through.
	 */
	public void testTheRefusalIsTakenBackOnceTheFormIsCorrect() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		TopLogicException refusal = applyResult(form);
		assertNotNull("Apply must be refused.", refusal);
		int[] retracted = { 0 };
		CommandErrors.show(new ErrorSink() {
			@Override
			public Runnable showRetractableError(HTMLFragment content) {
				return () -> retracted[0]++;
			}

			@Override
			public void showError(HTMLFragment content) {
				fail("The refusal of a form must be shown so that it can be taken back.");
			}

			@Override
			public void showWarning(HTMLFragment content) {
				fail("No warning expected.");
			}

			@Override
			public void showInfo(HTMLFragment content) {
				fail("No info expected.");
			}
		}, refusal);

		fieldOf(form, MandatoryConfig.NAME).setValue("");
		assertEquals("Still wrong: the message stays.", 0, retracted[0]);

		fieldOf(form, MandatoryConfig.NAME).setValue("given");
		assertEquals("Corrected: the message is taken back.", 1, retracted[0]);

		fieldOf(form, MandatoryConfig.NAME).setValue("changed");
		assertEquals("Taken back once.", 1, retracted[0]);
	}

	/** The lines a refusal lists below its headline - one per thing the user has to change. */
	private List<ResKey> applyRefusalDetails(TestableConfigFormControl form) {
		List<ResKey> details = new ArrayList<>();
		for (Throwable cause = applyResult(form).getCause(); cause != null; cause = cause.getCause()) {
			details.add(((I18NFailure) cause).getErrorKey());
		}
		return details;
	}

	/**
	 * A field's error is shown by its own chrome, under the field and with the error icon - the way
	 * every other form in the application shows one.
	 *
	 * <p>
	 * The input control marks itself (a red border, {@code aria-invalid}), but the message itself
	 * belongs to the chrome's error area, which is what carries the icon and the text. Nothing fed
	 * it: the chrome was built with no error and never told about a later one.
	 * </p>
	 */
	public void testAFieldErrorReachesItsChrome() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");

		assertEquals("The chrome around the field must show what the field rejected.",
			label(fieldOf(form, FormatConfig.TIMEOUT).getError()), chromeErrorOf(form, FormatConfig.TIMEOUT));
	}

	/** And it goes away again once the field accepts what it is given. */
	public void testAFieldErrorLeavesItsChromeAgain() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");

		fieldOf(form, FormatConfig.TIMEOUT).setValue("5h 10min");

		assertNull("A corrected field must not keep showing the old complaint.",
			chromeErrorOf(form, FormatConfig.TIMEOUT));
	}

	/** A violation the form places at a field reaches that field's chrome too. */
	public void testAViolationReachesItsChrome() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		applyResult(form);

		assertEquals("The refusal must be readable under the field it is about.",
			label(fieldOf(form, MandatoryConfig.NAME).getError()), chromeErrorOf(form, MandatoryConfig.NAME));
	}

	/**
	 * A warning is drawn by the same chrome the error is, in its own area: the value is questioned
	 * where it is entered, while the refusal over the sibling property keeps edit mode open.
	 */
	public void testAWarningReachesItsChrome() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, WarningConfig.NAME).setValue(null);
		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(-1));

		applyResult(form);

		List<ResKey> warnings = fieldOf(form, WarningConfig.AMOUNT).getWarnings();
		assertEquals("The constraint has one thing to say about this value.", 1, warnings.size());
		assertEquals("The warning must be readable under the field it is about.",
			List.of(label(warnings.get(0))), chromeWarningsOf(form, WarningConfig.AMOUNT));
	}

	/**
	 * The warning texts the chrome around the named property's field currently shows, or
	 * {@code null} if it shows none - the warning counterpart of
	 * {@link #chromeErrorOf(ReactControl, String)}, reading the same headless projection.
	 */
	@SuppressWarnings("unchecked")
	private List<String> chromeWarningsOf(ReactControl control, String propertyName) {
		if (control instanceof ReactFormFieldChromeControl chrome
			&& fieldOf(chrome, propertyName) != null) {
			return (List<String>) chrome.scriptingScalarState().get("warnings");
		}
		for (ReactControl child : control.displayedChildren()) {
			List<String> found = chromeWarningsOf(child, propertyName);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * The error text the chrome around the named property's field currently shows, or {@code null}
	 * if it shows none.
	 */
	private String chromeErrorOf(ReactControl control, String propertyName) {
		if (control instanceof ReactFormFieldChromeControl chrome
			&& fieldOf(chrome, propertyName) != null) {
			return (String) chrome.scriptingScalarState().get("error");
		}
		for (ReactControl child : control.displayedChildren()) {
			String found = chromeErrorOf(child, propertyName);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Presses Apply and hands back its result. */
	private TopLogicException applyResult(TestableConfigFormControl form) {
		return click(findButton(form, label(I18NConstants.APPLY)));
	}

	/**
	 * A warning is read while the value is being entered, not only once Apply is pressed.
	 *
	 * <p>
	 * Apply refuses over a violation and over nothing else, so a configuration whose only finding
	 * is a warning is applied - which leaves edit mode and rebuilds the form. A warning placed only
	 * by Apply would therefore be on screen for as long as some other finding happens to keep the
	 * form open, and never otherwise.
	 * </p>
	 */
	public void testAWarningIsShownWhileEditing() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(-1));

		List<ResKey> warnings = fieldOf(form, WarningConfig.AMOUNT).getWarnings();
		assertEquals("The constraint has one thing to say about the value just entered.", 1, warnings.size());
		assertEquals("The warning must be readable under the field without pressing Apply.",
			List.of(label(warnings.get(0))), chromeWarningsOf(form, WarningConfig.AMOUNT));
		assertNotNull("Nothing was applied: the form is still being edited.",
			findButton(form, label(I18NConstants.APPLY)));
	}

	/**
	 * A violation likewise. It keeps Apply from going through when Apply is pressed, but what it is
	 * about is the value the user just entered, and that is when it has something to say.
	 */
	public void testAViolationIsShownWhileEditing() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		assertNotNull("Clearing a mandatory value must say so at the field it was cleared in.",
			fieldOf(form, MandatoryConfig.NAME).getError());
		assertEquals("And the chrome around that field must show it.",
			label(fieldOf(form, MandatoryConfig.NAME).getError()), chromeErrorOf(form, MandatoryConfig.NAME));
		assertNotNull("A finding is not a refusal: edit mode stays open, nothing was refused.",
			findButton(form, label(I18NConstants.APPLY)));
	}

	/**
	 * A form without edit mode writes straight through, but its caller saves what it wrote - and
	 * refuses over the same findings. So the value is questioned where it is entered there, too.
	 */
	public void testAViolationIsShownWithoutEditMode() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		assertNotNull("Clearing a mandatory value must say so at the field, even without edit mode.",
			fieldOf(form, MandatoryConfig.NAME).getError());
	}

	/**
	 * A property displayed {@link FieldMode#IMMUTABLE immutable} shows its value, but does not
	 * accept a change, while the other properties stay editable.
	 */
	public void testImmutableFieldShowsItsValueOnly() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		config.setName("fixed");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		form.setFieldDisplays(Map.of(WarningConfig.NAME, new FieldDisplay(FieldMode.IMMUTABLE, false)));

		assertEquals("fixed", fieldOf(form, WarningConfig.NAME).getValue());
		assertFalse(fieldOf(form, WarningConfig.NAME).isEditable());
		assertFalse("Shown as a value, not as an inactive input.", fieldOf(form, WarningConfig.NAME).isDisabled());
		assertTrue(fieldOf(form, WarningConfig.AMOUNT).isEditable());
	}

	/** A property displayed {@link FieldMode#DISABLED disabled} is an input that cannot be used. */
	public void testDisabledFieldIsAnInactiveInput() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		form.setFieldDisplays(Map.of(WarningConfig.AMOUNT, new FieldDisplay(FieldMode.DISABLED, false)));

		assertTrue(fieldOf(form, WarningConfig.AMOUNT).isDisabled());
		assertFalse(fieldOf(form, WarningConfig.AMOUNT).isEditable());
	}

	/** A property displayed {@link FieldMode#INVISIBLE invisible} has no field. */
	public void testInvisibleFieldIsNotDisplayed() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		form.setFieldDisplays(Map.of(WarningConfig.AMOUNT, new FieldDisplay(FieldMode.INVISIBLE, false)));

		assertNull(fieldOf(form, WarningConfig.AMOUNT));
		assertNotNull(fieldOf(form, WarningConfig.NAME));
	}

	/**
	 * A property the user interface requires is marked as mandatory and refuses the save without a
	 * value, although the property does not declare it - a collection without entries as well.
	 */
	public void testMandatoryByDisplayRefusesTheSave() {
		CollectionConfig config = TypedConfiguration.newConfigItem(CollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		form.setFieldDisplays(Map.of(
			CollectionConfig.NAME, new FieldDisplay(null, true),
			CollectionConfig.ITEMS, new FieldDisplay(null, true)));

		assertTrue(fieldOf(form, CollectionConfig.NAME).isMandatory());
		assertNotNull("Without a value, the save is refused.", form.checkForSave());
		assertNotNull(fieldOf(form, CollectionConfig.NAME).getError());

		config.setName("given");
		ConfigValidation.Refusal refusal = form.checkForSave();
		assertNotNull("The list has no entry yet.", refusal);
		assertEquals(1, refusal.details().size());

		ListEntry entry = TypedConfiguration.newConfigItem(ListEntry.class);
		config.getItems().add(entry);
		assertNull(form.checkForSave());
	}

	/**
	 * A collection displayed {@link FieldMode#DISABLED disabled} offers no entry to add or remove,
	 * and the fields of its entries are inactive inputs.
	 */
	public void testDisabledGroupOffersNothingAndDisablesItsFields() {
		CollectionConfig config = TypedConfiguration.newConfigItem(CollectionConfig.class);
		ListEntry entry = TypedConfiguration.newConfigItem(ListEntry.class);
		entry.setTitle("a");
		config.getItems().add(entry);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		form.setFieldDisplays(Map.of(CollectionConfig.ITEMS, new FieldDisplay(FieldMode.DISABLED, false)));

		assertNull("Nothing can be added.", findAddButton(form));
		assertTrue(fieldOf(form, ListEntry.TITLE).isDisabled());
		assertFalse(fieldOf(form, ListEntry.TITLE).isEditable());
		assertTrue("Other properties stay editable.", fieldOf(form, CollectionConfig.NAME).isEditable());
	}

	/**
	 * Changing one field does not flag another mandatory field the user has not touched yet - one
	 * of an entry just added, say: the user had no chance to fill it. The save reveals it.
	 */
	public void testChangingAFieldDoesNotFlagAnUntouchedMandatoryValue() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(5));

		assertNull("The mandatory value nobody touched yet is not complained about.",
			fieldOf(form, WarningConfig.NAME).getError());
		assertNull("Nor by the chrome around the field.", chromeErrorOf(form, WarningConfig.NAME));
		assertFalse(form.hasVisibleErrors());

		assertNotNull("The save refuses.", form.checkForSave());
		assertNotNull("And reveals the missing value at its field.", fieldOf(form, WarningConfig.NAME).getError());
	}

	/**
	 * A form without edit mode is saved by its caller, which asks the form first: an untouched
	 * mandatory property refuses, and the check puts the violation on the field.
	 */
	public void testCheckForSaveRefusesAnUntouchedMandatoryValue() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		assertNotNull("A missing mandatory value refuses the save.", form.checkForSave());
		assertNotNull("The check makes the violation visible at the field.",
			fieldOf(form, MandatoryConfig.NAME).getError());
		assertTrue(form.hasVisibleErrors());
	}

	/** Input a field rejected never reached the configuration, but refuses the save all the same. */
	public void testCheckForSaveRefusesARejectedInput() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);
		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");

		assertNotNull("A rejected input refuses the save.", form.checkForSave());
	}

	/** Input a field rejected is an unsaved change, until it is corrected or the edit is cancelled. */
	public void testARejectedInputIsAnUnsavedChange() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		int[] changes = new int[1];
		form.observeDirty(() -> changes[0]++);
		Object stored = fieldOf(form, FormatConfig.TIMEOUT).getValue();

		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");
		assertTrue(form.isDirty());
		assertEquals(1, changes[0]);

		fieldOf(form, FormatConfig.TIMEOUT).setValue(stored);
		assertFalse(form.isDirty());
		assertEquals(2, changes[0]);

		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");
		form.discard();
		assertFalse(form.isDirty());
		assertEquals(4, changes[0]);
	}

	/** A form without findings may be saved. */
	public void testCheckForSavePassesAValidForm() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		assertNull(form.checkForSave());
		assertFalse(form.hasVisibleErrors());
	}

	/**
	 * Whoever disables a command while the form shows errors is told when errors appear and when
	 * they are gone again.
	 */
	public void testVisibleErrorsAreObserved() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);
		int[] notified = { 0 };
		Runnable stop = form.observeValidity(() -> notified[0]++);

		fieldOf(form, MandatoryConfig.NAME).setValue(null);
		assertTrue(form.hasVisibleErrors());
		assertTrue("A new error is reported.", notified[0] > 0);

		int before = notified[0];
		fieldOf(form, MandatoryConfig.NAME).setValue("again");
		assertFalse(form.hasVisibleErrors());
		assertTrue("The error going away is reported.", notified[0] > before);

		stop.run();
		int stopped = notified[0];
		fieldOf(form, MandatoryConfig.NAME).setValue(null);
		assertEquals("No report after the observation ended.", stopped, notified[0]);
	}

	/**
	 * Opening such a form flags nothing yet, like entering edit mode: a verdict is on what the user
	 * did.
	 */
	public void testWithoutEditModeOpeningFlagsNothing() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		assertNull("An untouched form must not turn red.", fieldOf(form, MandatoryConfig.NAME).getError());
	}

	/**
	 * And it goes away again once the value it was about is corrected, without Apply.
	 *
	 * <p>
	 * The field takes its own verdict back the moment it is given a different value - a verdict
	 * describes the value it was passed. What this says is that the check that follows does not put
	 * it straight back: the warning is gone because it no longer holds, not because nobody looked.
	 * </p>
	 */
	public void testAWarningLeavesAgainWhileEditing() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(-1));

		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(1));

		assertTrue("A corrected value must not keep the old remark.",
			fieldOf(form, WarningConfig.AMOUNT).getWarnings().isEmpty());
		assertNull("Nor must the chrome around it.", chromeWarningsOf(form, WarningConfig.AMOUNT));
	}

	/**
	 * A constraint reaching into another item flags both ends while editing, and fixing the other
	 * end clears the flag on the first one.
	 *
	 * <p>
	 * The field that carries the flag is not the field that is corrected here, so the field cannot
	 * take its own verdict back - only the check that runs over the whole configuration afterwards
	 * can. Left behind, it would be an error pointing at a value nothing is wrong with.
	 * </p>
	 */
	public void testTheOtherEndOfACrossItemConstraintIsClearedWhileEditing() {
		CrossRefConfig config = TypedConfiguration.newConfigItem(CrossRefConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		fieldOf(form, CrossRefConfig.AMOUNT).setValue(Integer.valueOf(10));
		assertNotNull("The value exceeds the limit, which must be said at the field entering it.",
			fieldOf(form, CrossRefConfig.AMOUNT).getError());
		assertNotNull("And at the referenced end, inside the other item.",
			fieldOf(form, LimitConfig.MAX).getError());

		fieldOf(form, LimitConfig.MAX).setValue(Integer.valueOf(20));

		assertNull("Raising the limit settles the constraint, so the flag at the other end must go.",
			fieldOf(form, CrossRefConfig.AMOUNT).getError());
		assertNull("Along with the one at the end that was corrected.",
			fieldOf(form, LimitConfig.MAX).getError());
		assertNotNull("None of this was an Apply: the form is still being edited.",
			findButton(form, label(I18NConstants.APPLY)));
	}

	/**
	 * Entering edit mode flags nothing. A finding is a verdict on what the user did, and a form
	 * opened over a configuration whose mandatory value is empty must not turn red before it has
	 * been touched - that is a form telling the user off for opening it.
	 */
	public void testEnteringEditModeFlagsNothingYet() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		click(findButton(form, label(I18NConstants.EDIT)));

		assertNull("The empty mandatory value must not be complained about yet.",
			fieldOf(form, MandatoryConfig.NAME).getError());
		assertNull("Nor by the chrome around the field.", chromeErrorOf(form, MandatoryConfig.NAME));
	}

	/**
	 * An entry that is still being filled in is not complained about while it is being filled in.
	 */
	public void testALiveCheckDoesNotMarkAnUnconfirmedEntry() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));

		fieldOf(form, ListEntry.TITLE).setValue("still typing");

		assertNull("An entry being filled in must not be complained about.",
			fieldOf(form, ListEntry.TITLE).getError());
	}

	/**
	 * Apply confirms an entry the user filled in but did not confirm, as if the user had confirmed
	 * it, and applies it together with the rest.
	 */
	public void testApplyConfirmsANamedEntry() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));
		fieldOf(form, ListEntry.TITLE).setValue("typed but not confirmed");

		assertNull("Apply must go through.", applyRefusal(form));

		assertNotNull("Applying must have returned to view mode.", findButton(form, label(I18NConstants.EDIT)));
		assertEquals(1, config.getEntries().size());
		assertEquals("typed but not confirmed", config.getEntries().get(0).getTitle());
	}

	/**
	 * Of two new entries given the same key, only the first can be confirmed: the second refuses
	 * Apply, rather than being thrown away without a word, and stays pending with the reason at its
	 * key field. Nothing is applied.
	 */
	public void testApplyIsRefusedWhileAnEntryCannotBeConfirmed() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));
		pendingKeyField(form).setValue("same");
		click(findAddButton(form));
		pendingKeyField(form).setValue("same");

		ResKey refusal = applyRefusal(form);

		assertNotNull("Apply must be refused.", refusal);
		assertEquals(I18NConstants.ERROR_ENTRY_NOT_TAKEN__REASON, refusal.plain());
		assertNotNull("The form must stay in edit mode.", findButton(form, label(I18NConstants.APPLY)));
		assertEquals("Nothing must have been applied.", 0, config.getEntries().size());
		assertNotNull("The refused entry must still be pending.", findButton(form, label(I18NConstants.CONFIRM_ENTRY)));
		assertNotNull("The refused entry itself must say why it was not taken.",
			pendingKeyField(form).getError());
	}

	/** A key already taken refuses Apply the same way, and leaves the entry pending. */
	public void testApplyIsRefusedForATakenKey() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		ListEntry existing = TypedConfiguration.newConfigItem(ListEntry.class);
		existing.setTitle("taken");
		config.getEntries().add(existing);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));
		ConfigFieldModel pendingKey = pendingKeyField(form);
		pendingKey.setValue("taken");

		ResKey refusal = applyRefusal(form);

		assertNotNull("Apply must be refused.", refusal);
		assertEquals(I18NConstants.ERROR_ENTRY_NOT_TAKEN__REASON, refusal.plain());
		assertNotNull("The form must stay in edit mode.", findButton(form, label(I18NConstants.APPLY)));
		assertEquals("Nothing must have been applied.", 1, config.getEntries().size());
		assertNotNull("The entry must still be pending.", findButton(form, label(I18NConstants.CONFIRM_ENTRY)));
	}

	/**
	 * A confirmed entry shows the static method picked as implementation of its check while the
	 * entry was pending: the entry is rendered again when it is confirmed, and the type it displays
	 * is derived from the value.
	 */
	public void testConfirmedEntryShowsTheMethodPickedWhilePending() {
		CheckEntriesConfig config = TypedConfiguration.newConfigItem(CheckEntriesConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));

		pick(findChooseButton(form), MethodReference.class);
		String methodLabel = findTypeDisplay(form);
		assertNotNull("The picked implementation is displayed.", methodLabel);
		fieldOf(form, MethodReference.Config.METHOD).setValue(ACCEPT_NONE);
		pendingKeyField(form).setValue("entry");
		click(findButton(form, label(I18NConstants.CONFIRM_ENTRY)));

		assertEquals(methodLabel, findTypeDisplay(form));
		assertEquals(ACCEPT_NONE, fieldOf(form, MethodReference.Config.METHOD).getValue());

		assertNull(applyRefusal(form));
		PolymorphicConfiguration<? extends Check> check = config.getEntries().get(0).getCheck();
		assertEquals(MethodReference.class, check.getImplementationClass());
		assertEquals(ACCEPT_NONE, ((MethodReference.Config<?>) check).getMethod());
	}

	/** Confirming the entry clears the way: Apply then goes through and keeps the entry. */
	public void testApplyProceedsOnceTheEntryIsConfirmed() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));
		fieldOf(form, ListEntry.TITLE).setValue("confirmed");
		click(findButton(form, label(I18NConstants.CONFIRM_ENTRY)));

		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Applying must have returned to view mode.", findButton(form, label(I18NConstants.EDIT)));
		assertEquals(1, config.getEntries().size());
		assertEquals("confirmed", config.getEntries().get(0).getTitle());
	}

	/** Discarding the entry clears the way too. */
	public void testApplyProceedsOnceTheEntryIsDiscarded() {
		KeyedCollectionConfig config = TypedConfiguration.newConfigItem(KeyedCollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findAddButton(form));

		click(findButton(form, label(I18NConstants.REMOVE_ENTRY)));
		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Applying must have returned to view mode.", findButton(form, label(I18NConstants.EDIT)));
		assertEquals(0, config.getEntries().size());
	}

	/** Without edit mode the form is the editor, writing straight through. */
	public void testWithoutEditModeThereAreNoButtons() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		assertNull(findButton(form, label(I18NConstants.EDIT)));
		assertNull(findButton(form, label(I18NConstants.APPLY)));
	}

	/** In view mode there is one button, and it starts editing. */
	public void testEditStartsTheWorkingCopy() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		click(findButton(form, label(I18NConstants.EDIT)));

		assertNotNull("Edit mode offers Apply.", findButton(form, label(I18NConstants.APPLY)));
		assertNotNull("Edit mode offers Cancel.", findButton(form, label(I18NConstants.CANCEL)));
		assertNull("Edit mode does not offer Edit again.", findButton(form, label(I18NConstants.EDIT)));
	}

	/** Edit asks the form to take the keyboard focus, so that the user types right away. */
	public void testEditFocusesTheForm() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		String focus = "\"" + ControlState.FOCUS__PROP + "\":";
		assertFalse("No focus without Edit.", form.stateAsJSON().contains(focus));

		click(findButton(form, label(I18NConstants.EDIT)));

		assertTrue("Edit requests the focus.", form.stateAsJSON().contains(focus));
	}

	/** Typing while editing does not reach the item until Apply. */
	public void testApplyCarriesTheChangeOver() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		fieldOf(form, TestConfig.NAME).setValue("after");
		assertEquals("Nothing reaches the item while editing.", "before", config.getName());

		click(findButton(form, label(I18NConstants.APPLY)));

		assertEquals("after", config.getName());
		assertNotNull("Applying returns to view mode.", findButton(form, label(I18NConstants.EDIT)));
	}

	/**
	 * A warning is not a refusal: Apply carries the change over and leaves edit mode, with the
	 * questioned value written to the item like any other.
	 */
	public void testApplyProceedsWithNothingButAWarning() {
		WarningConfig config = TypedConfiguration.newConfigItem(WarningConfig.class);
		config.setName("given");
		config.setAmount(1);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, WarningConfig.AMOUNT).setValue(Integer.valueOf(-1));

		assertNull("A warning refuses nothing.", applyRefusal(form));

		assertEquals("The questioned value must have been carried over.", -1, config.getAmount());
		assertNotNull("Applying returns to view mode.", findButton(form, label(I18NConstants.EDIT)));
	}

	/** Cancel throws the copy away. */
	public void testCancelDiscardsTheChange() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, TestConfig.NAME).setValue("after");

		click(findButton(form, label(I18NConstants.CANCEL)));

		assertEquals("before", config.getName());
		assertNotNull(findButton(form, label(I18NConstants.EDIT)));
	}

	/**
	 * A violation keeps edit mode open and shows itself at the field - the whole point of applying
	 * rather than writing through.
	 */
	public void testApplyIsRefusedAndReportedAtTheField() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Edit mode must stay open.", findButton(form, label(I18NConstants.APPLY)));
		assertNotNull("The violation must show at its own field.",
			fieldOf(form, MandatoryConfig.NAME).getError());
	}

	/** A refused Apply leaves the item alone. */
	public void testARefusedApplyChangesNothing() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		click(findButton(form, label(I18NConstants.APPLY)));

		assertEquals("given", config.getName());
	}

	/**
	 * A violation the editor has no field for must be said out loud at form level: without it,
	 * Apply refuses with nothing whatsoever on screen, and Cancel - discarding the work - is the
	 * only way out of the form.
	 */
	public void testAnUnplaceableViolationIsShownAtFormLevel() {
		HiddenMandatoryConfig config = TypedConfiguration.newConfigItem(HiddenMandatoryConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));

		List<ResKey> details = applyRefusalDetails(form);

		assertNotNull("Edit mode must stay open.", findButton(form, label(I18NConstants.APPLY)));
		assertEquals("A violation with no field of its own must still be named in the list.",
			1, details.size());
	}

	/**
	 * A violation that did reach its own field says nothing at form level - the field carries it.
	 * This is what pins
	 * {@link com.top_logic.layout.configedit.ConfigValidation#report(com.top_logic.layout.configedit.ConfigValidation.Findings, com.top_logic.layout.configedit.ConfigFieldIndex)}'s
	 * answer as actually being read, rather than a message shown on every refusal alike.
	 */
	public void testAPlacedViolationIsNotRepeatedAtFormLevel() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, MandatoryConfig.NAME).setValue(null);

		ResKey refusal = applyRefusal(form);

		assertNotNull("The violation must have reached its field.",
			fieldOf(form, MandatoryConfig.NAME).getError());
		assertEquals("A refused Apply says so, whether or not a field also shows why.",
			I18NConstants.ERROR_CANNOT_APPLY, refusal);
		assertEquals("And it names what has to change, so the user need not hunt the form for it.",
			1, applyRefusalDetails(form).size());
	}

	/**
	 * Apply must refuse while any field still rejects what was typed into it. The configuration
	 * itself is clean in that state - a rejected input never reached it - so nothing but the
	 * fields can tell, and applying would leave edit mode and drop the typed text unremarked.
	 */
	public void testApplyIsRefusedWhileAFieldRejectsItsInput() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, FormatConfig.NAME).setValue("after");
		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");
		assertNotNull("Precondition: the format must actually have rejected the input.",
			fieldOf(form, FormatConfig.TIMEOUT).getError());

		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Edit mode must stay open.", findButton(form, label(I18NConstants.APPLY)));
		assertEquals("Nothing may be carried over while an input is rejected.",
			"before", config.getName());
		assertNotNull("The rejected input must stay on screen to be corrected.",
			fieldOf(form, FormatConfig.TIMEOUT).getError());
	}

	/** Once the rejected input is corrected, the very same Apply goes through. */
	public void testApplyProceedsOnceTheRejectedInputIsCorrected() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, FormatConfig.NAME).setValue("after");
		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");
		click(findButton(form, label(I18NConstants.APPLY)));

		fieldOf(form, FormatConfig.TIMEOUT).setValue("5min");
		click(findButton(form, label(I18NConstants.APPLY)));

		assertEquals("after", config.getName());
		assertNotNull("Applying returns to view mode.", findButton(form, label(I18NConstants.EDIT)));
	}

	/**
	 * A refusal over unreadable input must say so at form level. Silence there is what makes Apply
	 * look like a button that does nothing.
	 */
	public void testTheRefusalOverUnreadableInputIsNotMute() {
		FormatConfig config = TypedConfiguration.newConfigItem(FormatConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, FormatConfig.TIMEOUT).setValue("5 potatoes");

		assertEquals("The refusal must name what went wrong.",
			I18NConstants.ERROR_INPUT_NOT_READABLE, applyRefusal(form));
	}

	/**
	 * A constraint reaching into another item flags both ends; fixing either one makes the
	 * configuration valid, and Apply must then go through. The other end's error was placed by this
	 * control, not by the field, so only this control can take it back - left behind, it turns every
	 * further Apply into a silent no-op with nothing on screen the user could act on.
	 */
	public void testApplyProceedsOnceOneEndOfACrossItemConstraintIsFixed() {
		CrossRefConfig config = TypedConfiguration.newConfigItem(CrossRefConfig.class);
		config.setAmount(10);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findButton(form, label(I18NConstants.APPLY)));
		assertNotNull("Precondition: the constraint flags the checked end.",
			fieldOf(form, CrossRefConfig.AMOUNT).getError());
		assertNotNull("Precondition: and the referenced end, inside the other item.",
			fieldOf(form, LimitConfig.MAX).getError());

		fieldOf(form, LimitConfig.MAX).setValue(Integer.valueOf(20));
		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Raising the limit makes the configuration valid, so Apply must go through.",
			findButton(form, label(I18NConstants.EDIT)));
		assertEquals(20, config.getLimit().getMax());
	}

	/**
	 * A violation is shown for exactly as long as it holds. The one at the referenced end of a
	 * cross-item constraint is not cleared by anything the user does to the field carrying it - it
	 * stops holding because a <em>different</em> field changed - so only the re-check can take it
	 * back, and a verdict left standing after its cause is gone is a verdict pointing at nothing.
	 */
	public void testAViolationIsNoLongerShownOnceItStopsHolding() {
		CrossRefWithHiddenConfig config = TypedConfiguration.newConfigItem(CrossRefWithHiddenConfig.class);
		config.setAmount(10);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		click(findButton(form, label(I18NConstants.APPLY)));
		assertNotNull("Precondition: the referenced end carries the violation.",
			fieldOf(form, LimitConfig.MAX).getError());

		fieldOf(form, CrossRefConfig.AMOUNT).setValue(Integer.valueOf(0));
		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("Precondition: the hidden mandatory property still refuses Apply.",
			findButton(form, label(I18NConstants.APPLY)));
		assertNull("The constraint holds again, so its violation must be gone from the field.",
			fieldOf(form, LimitConfig.MAX).getError());
	}

	/**
	 * An entry that is removed takes its fields' errors with it. Nothing clears the index between
	 * an entry being discarded and the next Apply - a refused Apply deliberately does not rebuild -
	 * so a field left registered for a row that is gone would refuse every further Apply over input
	 * nobody can reach any more.
	 */
	public void testARemovedEntrysRejectedInputNoLongerBlocksApply() {
		FormatEntriesConfig config = TypedConfiguration.newConfigItem(FormatEntriesConfig.class);
		config.getEntries().add(TypedConfiguration.newConfigItem(FormatEntry.class));
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		fieldOf(form, FormatEntry.TIMEOUT).setValue("5 potatoes");
		click(findButton(form, label(I18NConstants.APPLY)));
		assertNotNull("Precondition: the unreadable entry refuses Apply.",
			findButton(form, label(I18NConstants.APPLY)));

		click(findButton(form, label(I18NConstants.REMOVE_ENTRY)));
		click(findButton(form, label(I18NConstants.APPLY)));

		assertNotNull("With the entry gone, nothing is left to correct and Apply must go through.",
			findButton(form, label(I18NConstants.EDIT)));
		assertTrue("The entry was removed.", config.getEntries().isEmpty());
	}

	/**
	 * View mode - {@code withEditMode = true}, model not editing - must not let a field accept
	 * input: the whole point of a mode is that nothing reaches the item outside of one, and a
	 * field that still writes through defeats that regardless of what the buttons show.
	 */
	public void testViewModeFieldsAreNotEditable() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		assertFalse("A field must not accept input before Bearbeiten.",
			fieldOf(form, TestConfig.NAME).isEditable());

		click(findButton(form, label(I18NConstants.EDIT)));

		assertTrue("Edit mode makes the field editable again.",
			fieldOf(form, TestConfig.NAME).isEditable());
	}

	/**
	 * In view mode, the checkbox of a boolean property is told that its field accepts no input,
	 * like every other field of the form.
	 */
	public void testViewModeCheckboxIsNotEditable() {
		FlagConfig config = TypedConfiguration.newConfigItem(FlagConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		ReactCheckboxControl checkbox = findCheckbox(form);
		assertNotNull("A boolean property is drawn as a checkbox.", checkbox);
		assertEquals(Boolean.FALSE, checkbox.scriptingScalarState().get(FieldState.EDITABLE__PROP));

		click(findButton(form, label(I18NConstants.EDIT)));

		assertEquals(Boolean.TRUE, findCheckbox(form).scriptingScalarState().get(FieldState.EDITABLE__PROP));
	}

	private static ReactCheckboxControl findCheckbox(ReactControl control) {
		if (control instanceof ReactCheckboxControl checkbox) {
			return checkbox;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactCheckboxControl found = findCheckbox(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * View mode reaches a nested item's own fields too: a form is read-only at every nesting
	 * depth, not only at the top level.
	 */
	public void testViewModeNestedItemFieldsAreNotEditable() {
		NestedConfig config = TypedConfiguration.newConfigItem(NestedConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		assertFalse("A nested item's field must not accept input before Bearbeiten.",
			fieldOf(form, ListEntry.TITLE).isEditable());

		click(findButton(form, label(I18NConstants.EDIT)));

		assertTrue("Edit mode makes the nested field editable again.",
			fieldOf(form, ListEntry.TITLE).isEditable());
	}

	/**
	 * View mode must not offer a LIST/ARRAY/MAP property's own add/remove/reorder actions either -
	 * those are not fields, so nothing about {@link ConfigFieldModel#setEditable(boolean)} reaches
	 * them; the add button must not be rendered at all, not merely be present and disabled.
	 */
	public void testViewModeOffersNoCollectionAction() {
		CollectionConfig config = TypedConfiguration.newConfigItem(CollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		assertNull("No add button before Bearbeiten.", findAddButton(form));

		click(findButton(form, label(I18NConstants.EDIT)));

		assertNotNull("Edit mode offers the add button again.", findAddButton(form));
	}

	/**
	 * {@code withEditMode = false} must behave exactly as it always has: every field and every
	 * collection action stays offered, since this is the view designer's write-through case, not a
	 * mode with a view side to lock down.
	 */
	public void testWithoutEditModeEverythingStaysEditable() {
		CollectionConfig config = TypedConfiguration.newConfigItem(CollectionConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		assertTrue("The field must stay editable.", fieldOf(form, CollectionConfig.NAME).isEditable());
		assertNotNull("The add button must stay offered.", findAddButton(form));
	}

	/**
	 * View mode must close a single polymorphic ITEM property too, not just a plain field: a viewer
	 * could otherwise still remove the configured implementation and pick another one. The type of
	 * the value stays displayed.
	 */
	public void testViewModePolymorphicItemOffersNoChange() {
		PolyConfig config = TypedConfiguration.newConfigItem(PolyConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		assertNull("No choice is offered before Bearbeiten.", findChooseButton(form));

		click(findButton(form, label(I18NConstants.EDIT)));

		pick(findChooseButton(form), HandlerB.class);
		assertNotNull("Edit mode offers to remove the value.", findButton(form, label(I18NConstants.REMOVE_VALUE)));
		assertNotNull("The type is displayed.", findTypeDisplay(form));
	}

	/**
	 * View mode must close a polymorphic collection too - a different code path from
	 * {@link #testViewModePolymorphicItemOffersNoChange()}: {@link ConfigListEditorControl} offers
	 * the options for a new entry, not {@link PolymorphicItemControl}. The type of an entry stays
	 * displayed.
	 */
	public void testViewModePolymorphicListOffersNoChoice() {
		PolyListConfig config = TypedConfiguration.newConfigItem(PolyListConfig.class);
		config.getItems().add(TypedConfiguration.newConfigItem(HandlerAConfig.class));
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);

		assertNull("No choice is offered before Bearbeiten.", findChooseButton(form));

		click(findButton(form, label(I18NConstants.EDIT)));

		assertNotNull("Edit mode offers the choice of a new entry.", findChooseButton(form));
	}

	/**
	 * Asked for toolbar commands, the form draws no buttons of its own - the enclosing toolbar
	 * renders them, and a form that also drew them would show each command twice.
	 */
	public void testToolbarCommandsAreNotDrawnAsButtons() {
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(),
			TypedConfiguration.newConfigItem(MandatoryConfig.class), ConfigFormControl.Commands.TOOLBAR);

		assertNull("Edit must not appear as a button of the form.",
			findButton(form, label(I18NConstants.EDIT)));
		assertEquals("The form renders the editor and nothing else.", 1, form.children().size());
	}

	/**
	 * The three commands are offered, and each one applies to exactly the mode it belongs to.
	 */
	public void testTheCommandsFollowTheMode() {
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(),
			TypedConfiguration.newConfigItem(MandatoryConfig.class), ConfigFormControl.Commands.TOOLBAR);

		CommandModel edit = command(form, "configFormEdit");
		CommandModel apply = command(form, "configFormApply");
		CommandModel cancel = command(form, "configFormCancel");

		assertTrue("Only Edit applies in view mode.", edit.isVisible());
		assertFalse(apply.isVisible());
		assertFalse(cancel.isVisible());

		edit.executeCommand(createTestContext());

		assertFalse("Edit means nothing once editing has started.", edit.isVisible());
		assertTrue(apply.isVisible());
		assertTrue(cancel.isVisible());

		cancel.executeCommand(createTestContext());

		assertTrue("Cancel returns to view mode.", edit.isVisible());
		assertFalse(apply.isVisible());
	}

	/**
	 * A mode change tells the commands to re-read their state: the toolbar holds the command
	 * instances rather than the form's children, so nothing else would make it look again.
	 */
	public void testAModeChangeNotifiesTheCommands() {
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(),
			TypedConfiguration.newConfigItem(MandatoryConfig.class), ConfigFormControl.Commands.TOOLBAR);
		CommandModel edit = command(form, "configFormEdit");
		int[] notifications = new int[1];
		edit.addStateChangeListener(() -> notifications[0]++);

		edit.executeCommand(createTestContext());

		assertTrue("Entering edit mode must have told the command to look again.", notifications[0] > 0);
	}

	/** Without toolbar commands asked for, none are offered - the buttons are drawn instead. */
	public void testInlineFormOffersNoCommands() {
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(),
			TypedConfiguration.newConfigItem(MandatoryConfig.class), true);

		assertTrue("An inline form has nothing to contribute to a toolbar.", form.commands().isEmpty());
		assertNotNull("...because it draws the button itself.", findButton(form, label(I18NConstants.EDIT)));
	}

	/**
	 * An {@link ConfigFormControl.EditAction} that records what it was run over and keeps the
	 * completion for the test to run.
	 */
	private static final class RecordingAction implements ConfigFormControl.EditAction {

		ConfigurationItem _edited;

		Runnable _done;

		@Override
		public void run(ConfigurationItem edited, Runnable done) {
			_edited = edited;
			_done = done;
		}
	}

	/** A form in a toolbar whose Save runs the given action. */
	private TestableConfigFormControl savingForm(ConfigurationItem config, ConfigFormControl.EditAction onSave) {
		return new TestableConfigFormControl(createTestContext(), config, ConfigFormControl.Commands.TOOLBAR,
			onSave, null);
	}

	/** With an action to run on save, the command is Save rather than Apply. */
	public void testASaveActionMakesApplyASave() {
		TestableConfigFormControl form =
			savingForm(TypedConfiguration.newConfigItem(TestConfig.class), new RecordingAction());

		CommandModel save = command(form, ConfigFormControl.SAVE_COMMAND);
		assertEquals(label(I18NConstants.SAVE), save.getLabel());
		for (CommandModel command : form.commands()) {
			assertFalse("No Apply beside Save.", ConfigFormControl.APPLY_COMMAND.equals(command.getName()));
		}
	}

	/**
	 * Save runs the action over the edited working copy, and carries the copy over only once the
	 * action reports success.
	 */
	public void testSaveRunsTheActionOverTheWorkingCopy() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		RecordingAction onSave = new RecordingAction();
		TestableConfigFormControl form = savingForm(config, onSave);
		command(form, ConfigFormControl.EDIT_COMMAND).executeCommand(createTestContext());
		fieldOf(form, TestConfig.NAME).setValue("after");

		command(form, ConfigFormControl.SAVE_COMMAND).executeCommand(createTestContext());

		assertNotSame("The action works on the copy, not on the item.", config, onSave._edited);
		assertEquals("after", ((TestConfig) onSave._edited).getName());
		assertEquals("Nothing is carried over before the action succeeded.", "before", config.getName());
		assertTrue("The form stays in edit mode until the action succeeded.", form.isEditMode());

		onSave._done.run();

		assertEquals("after", config.getName());
		assertFalse("A successful save leaves edit mode.", form.isEditMode());
		assertFalse(form.isDirty());
	}

	/** An action that fails leaves the form in edit mode with the edits intact. */
	public void testAFailingSaveActionKeepsTheEdits() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		TestableConfigFormControl form = savingForm(config, (edited, done) -> {
			throw new IllegalStateException("Storage failed.");
		});
		command(form, ConfigFormControl.EDIT_COMMAND).executeCommand(createTestContext());
		fieldOf(form, TestConfig.NAME).setValue("after");

		try {
			command(form, ConfigFormControl.SAVE_COMMAND).executeCommand(createTestContext());
			fail("The failure of the action must reach the command.");
		} catch (IllegalStateException ex) {
			// Expected.
		}

		assertTrue(form.isEditMode());
		assertEquals("after", fieldOf(form, TestConfig.NAME).getValue());
		assertEquals("before", config.getName());
		assertTrue(form.isDirty());
	}

	/** A configuration that does not pass its check is not handed to the action at all. */
	public void testARefusedSaveDoesNotRunTheAction() {
		MandatoryConfig config = TypedConfiguration.newConfigItem(MandatoryConfig.class);
		config.setName("given");
		RecordingAction onSave = new RecordingAction();
		TestableConfigFormControl form = savingForm(config, onSave);
		command(form, ConfigFormControl.EDIT_COMMAND).executeCommand(createTestContext());
		fieldOf(form, MandatoryConfig.NAME).setValue("");

		assertFalse("Save is disabled while the error is on display.",
			command(form, ConfigFormControl.SAVE_COMMAND).isExecutable());
		try {
			form.save();
			fail("A configuration that does not pass its check must be refused.");
		} catch (TopLogicException ex) {
			// Expected.
		}

		assertNull("The action must not see a configuration that failed its check.", onSave._edited);
		assertTrue(form.isEditMode());
	}

	/** Cancel runs its action before the copy is dropped. */
	public void testCancelRunsItsActionFirst() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		RecordingAction onCancel = new RecordingAction();
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config,
			ConfigFormControl.Commands.TOOLBAR, null, onCancel);
		command(form, ConfigFormControl.EDIT_COMMAND).executeCommand(createTestContext());
		fieldOf(form, TestConfig.NAME).setValue("after");

		command(form, ConfigFormControl.CANCEL_COMMAND).executeCommand(createTestContext());
		assertTrue("The copy is kept until the action succeeded.", form.isEditMode());

		onCancel._done.run();

		assertFalse(form.isEditMode());
		assertEquals("before", config.getName());
	}

	/**
	 * The form holds unsaved changes exactly while its working copy differs from the item, and
	 * says so whenever that changes.
	 */
	public void testDirtyFollowsTheWorkingCopy() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setName("before");
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		int[] notifications = new int[1];
		form.observeDirty(() -> notifications[0]++);

		click(findButton(form, label(I18NConstants.EDIT)));
		assertFalse("A fresh working copy holds nothing unsaved.", form.isDirty());
		assertEquals(0, notifications[0]);

		fieldOf(form, TestConfig.NAME).setValue("after");
		assertTrue(form.isDirty());
		assertEquals(1, notifications[0]);

		fieldOf(form, TestConfig.NAME).setValue("before");
		assertFalse("An edit taken back leaves nothing unsaved.", form.isDirty());
		assertEquals(2, notifications[0]);

		fieldOf(form, TestConfig.NAME).setValue("after");
		form.discard();
		assertFalse(form.isDirty());
		assertFalse(form.isEditMode());
		assertEquals("before", config.getName());
		assertEquals(4, notifications[0]);
	}

	/**
	 * Removing the last entry of a collection is a change, although the editor has no field left
	 * to report it: the form holds an unsaved change, and Apply stores the empty collection.
	 */
	public void testRemovingTheLastEntryIsAChange() {
		FormatEntriesConfig config = TypedConfiguration.newConfigItem(FormatEntriesConfig.class);
		config.getEntries().add(TypedConfiguration.newConfigItem(FormatEntry.class));
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		assertFalse(form.isDirty());

		click(findButton(form, label(I18NConstants.REMOVE_ENTRY)));
		assertTrue("Removing the only entry leaves an unsaved change.", form.isDirty());

		click(findButton(form, label(I18NConstants.APPLY)));
		assertTrue("The empty collection is stored.", config.getEntries().isEmpty());
	}

	/**
	 * Adding an entry without any field is a change, although the editor reports no new field.
	 */
	public void testAddingAnEntryWithoutFieldsIsAChange() {
		EmptyEntriesConfig config = TypedConfiguration.newConfigItem(EmptyEntriesConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, true);
		click(findButton(form, label(I18NConstants.EDIT)));
		assertFalse(form.isDirty());

		click(findAddButton(form));
		assertTrue("Adding an entry leaves an unsaved change.", form.isDirty());
	}

	/** An entry without properties. */
	public interface EmptyEntry extends ConfigurationItem {
		// No properties.
	}

	/** A configuration holding {@link EmptyEntry}s. */
	public interface EmptyEntriesConfig extends ConfigurationItem {

		/** Property name for {@link #getEntries()}. */
		String ENTRIES = "entries";

		@Name(ENTRIES)
		java.util.List<EmptyEntry> getEntries();
	}

	/** Without an edit mode, the form writes straight through and never holds anything unsaved. */
	public void testWriteThroughIsNeverDirty() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigFormControl form = new TestableConfigFormControl(createTestContext(), config, false);

		fieldOf(form, TestConfig.NAME).setValue("after");

		assertEquals("after", config.getName());
		assertFalse(form.isDirty());
	}

	/** The form's command with the given technical name. */
	private CommandModel command(ConfigFormControl form, String name) {
		for (CommandModel command : form.commands()) {
			if (name.equals(command.getName())) {
				return command;
			}
		}
		fail("No command named '" + name + "' among " + form.commands().size() + " offered.");
		return null;
	}

	/**
	 * Suite requiring {@link TypeIndex} for {@link TypedConfiguration} and
	 * {@link ThreadContextManager} for the field label resolution the editor and the mandatory
	 * violation message use.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigFormControl.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE));
	}
}
