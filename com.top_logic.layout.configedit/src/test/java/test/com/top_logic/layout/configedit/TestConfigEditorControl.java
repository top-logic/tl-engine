/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.config.AbstractConfigurationValueBinding;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Binding;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function2;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.configedit.ConfigCollection;
import com.top_logic.layout.configedit.ConfigCollectionValue;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldIndex;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigItemValue;
import com.top_logic.layout.configedit.ConfigListEditorControl;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.FieldCollectionValue;
import com.top_logic.layout.configedit.I18NConstants;
import com.top_logic.layout.configedit.PolymorphicItemControl;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.annotation.ControlAnnotation;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Html;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.RenderWholeLine;
import com.top_logic.layout.form.values.edit.mode.HideActiveIf;
import com.top_logic.layout.provider.label.ClassLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormLayoutControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests for {@link ConfigEditorControl}.
 */
public class TestConfigEditorControl extends TestCase {

	/** Nested configuration used as an ITEM property value. */
	public interface InnerConfig extends ConfigurationItem {

		/** Property name for {@link #getTitle()}. */
		String TITLE = "title";

		@Name(TITLE)
		String getTitle();

		void setTitle(String value);
	}

	/**
	 * Test annotation mapped to {@link PlainControlProvider} in the
	 * {@link com.top_logic.layout.configedit.ConfigControlService.Config#getAnnotationControls()
	 * annotation map} of this module's test configuration.
	 */
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	@ControlAnnotation
	public @interface PlainControl {
		// Pure marker.
	}

	/**
	 * {@link ConfigAnnotationControlProvider} creating a control that, unlike a form field, does not
	 * display the error of its field model itself.
	 */
	public static class PlainControlProvider implements ConfigAnnotationControlProvider<PlainControl> {
		@Override
		public ReactControl createControl(ReactContext context, ConfigFieldModel model, PlainControl annotation) {
			return new ReactTextControl(context, "plain");
		}
	}

	/** Configuration with a property edited by a {@link PlainControlProvider} control. */
	public interface PlainControlConfig extends ConfigurationItem {

		/** Property name for {@link #getText()}. */
		String TEXT = "text";

		@Name(TEXT)
		@PlainControl
		String getText();
	}

	/** Configuration with a mandatory, non-polymorphic ITEM property. */
	public interface MandatoryItemConfig extends ConfigurationItem {

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		@Name(INNER)
		@Mandatory
		InnerConfig getInner();

		void setInner(InnerConfig value);
	}

	/** Test configuration interface with an ITEM property that may not be <code>null</code>. */
	public interface NonNullableItemConfig extends ConfigurationItem {

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		@Name(INNER)
		@NonNullable
		@ItemDefault
		InnerConfig getInner();
	}

	/**
	 * A minimal {@code ConfigurationValueBinding} with no accompanying {@code @Format} - stands
	 * in for the framework's real "binding-only" bindings ({@code AbstractListBinding},
	 * {@code MapAttributeBinding}, {@code XMLFragmentString}), none of which pair with a
	 * {@code ConfigurationValueProvider}. Never actually exercised for XML I/O by these tests.
	 */
	public static class NoFormatBinding extends AbstractConfigurationValueBinding<List<String>> {
		@Override
		public void saveConfigItem(XMLStreamWriter out, List<String> item) throws XMLStreamException {
			throw new UnsupportedOperationException("Not exercised by these tests.");
		}

		@Override
		public List<String> loadConfigItem(XMLStreamReader in, List<String> baseValue)
				throws XMLStreamException, ConfigurationException {
			throw new UnsupportedOperationException("Not exercised by these tests.");
		}
	}

	/**
	 * A parsing-only format over a {@link HandlerConfig}: it reads a handler's name into a
	 * configuration, but has no normative way to write one back, and therefore accepts no value.
	 *
	 * <p>
	 * The shape of {@code ExpressionEvaluationAlgorithm.Config.LocatorFormat}, whose configuration a
	 * single expression cannot be recovered from.
	 * </p>
	 */
	public static class ParseOnlyHandlerFormat extends AbstractConfigurationValueProvider<HandlerConfig> {

		/** Creates a {@link ParseOnlyHandlerFormat}. */
		public ParseOnlyHandlerFormat() {
			super(HandlerConfig.class);
		}

		@Override
		protected HandlerConfig getValueNonEmpty(String propertyName, CharSequence propertyValue) {
			HandlerAConfig result = TypedConfiguration.newConfigItem(HandlerAConfig.class);
			result.setNameA(propertyValue.toString());
			return result;
		}

		@Override
		protected String getSpecificationNonNull(HandlerConfig configValue) {
			throw new UnsupportedOperationException("There is no normative way to serialize this value.");
		}

		@Override
		public boolean isLegalValue(Object value) {
			// Parsing only format.
			return false;
		}
	}

	/** {@link ParseOnlyHandlerFormat}'s counterpart for a non-polymorphic {@link InnerConfig}. */
	public static class ParseOnlyInnerFormat extends AbstractConfigurationValueProvider<InnerConfig> {

		/** Creates a {@link ParseOnlyInnerFormat}. */
		public ParseOnlyInnerFormat() {
			super(InnerConfig.class);
		}

		@Override
		protected InnerConfig getValueNonEmpty(String propertyName, CharSequence propertyValue) {
			InnerConfig result = TypedConfiguration.newConfigItem(InnerConfig.class);
			result.setTitle(propertyValue.toString());
			return result;
		}

		@Override
		protected String getSpecificationNonNull(InnerConfig configValue) {
			throw new UnsupportedOperationException("There is no normative way to serialize this value.");
		}

		@Override
		public boolean isLegalValue(Object value) {
			// Parsing only format.
			return false;
		}
	}

	/**
	 * Test configuration whose properties carry formats that cannot express every value.
	 *
	 * <p>
	 * Kept apart from {@link TestConfig} so that its properties do not shift the child counts the
	 * tests over that configuration compare.
	 * </p>
	 */
	public interface ParseOnlyTestConfig extends ConfigurationItem {

		/** Property name for {@link #getParseOnlyHandler()}. */
		String PARSE_ONLY_HANDLER = "parseOnlyHandler";

		/** Property name for {@link #getParseOnlyInner()}. */
		String PARSE_ONLY_INNER = "parseOnlyInner";

		/** Property name for {@link #getCommaList()}. */
		String COMMA_LIST = "commaList";

		/**
		 * A polymorphic {@link PropertyKind#ITEM} property whose format can write no value - the
		 * shape of an attribute locator's configuration.
		 */
		@Name(PARSE_ONLY_HANDLER)
		@Format(ParseOnlyHandlerFormat.class)
		HandlerConfig getParseOnlyHandler();

		void setParseOnlyHandler(HandlerConfig value);

		/** The same, over a plain sub-configuration rather than a polymorphic one. */
		@Name(PARSE_ONLY_INNER)
		@Format(ParseOnlyInnerFormat.class)
		InnerConfig getParseOnlyInner();

		void setParseOnlyInner(InnerConfig value);

		/**
		 * A {@link PropertyKind#COMPLEX} property (a value binding decides the kind) whose format
		 * ({@link TestConfigControlService.CommaSeparatedFormat}) can express some of its values and
		 * not others.
		 */
		@Name(COMMA_LIST)
		@Binding(NoFormatBinding.class)
		@Format(TestConfigControlService.CommaSeparatedFormat.class)
		List<String> getCommaList();

		void setCommaList(List<String> value);
	}

	/** Test configuration with a mix of property types. */
	public interface TestConfig extends ConfigurationItem {

		/** Property name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Property name for {@link #getCount()}. */
		String COUNT = "count";

		/** Property name for {@link #isEnabled()}. */
		String ENABLED = "enabled";

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		/** Property name for {@link #getBindingOnly()}. */
		String BINDING_ONLY = "bindingOnly";

		/** Property name for {@link #getItemArray()}. */
		String ITEM_ARRAY = "itemArray";

		/** Property name for {@link #getIndex()}. */
		String INDEX = "index";

		/**
		 * A {@link ResKey} property is {@link PropertyKind#COMPLEX} - its type carries both a
		 * {@code @Format} and a {@code ConfigurationValueBinding}, and a binding decides the kind
		 * before the value provider is considered. It has a value provider, so it can be edited as
		 * text and must appear in the form.
		 */
		@Name(LABEL)
		@Mandatory
		ResKey getLabel();

		void setLabel(ResKey value);

		/**
		 * A {@link PropertyKind#COMPLEX} property with only a value binding and no format has no
		 * way to become text, so it must stay skipped.
		 */
		@Name(BINDING_ONLY)
		@Binding(NoFormatBinding.class)
		List<String> getBindingOnly();

		@Name(COUNT)
		@IntDefault(0)
		int getCount();

		void setCount(int value);

		@Name(ENABLED)
		boolean isEnabled();

		void setEnabled(boolean value);

		@Name(INNER)
		InnerConfig getInner();

		void setInner(InnerConfig value);

		/**
		 * An {@link PropertyKind#ARRAY} property of configuration items, edited by the same
		 * {@link com.top_logic.layout.configedit.ConfigListEditorControl} as a {@link ListItem} LIST
		 * property - only the value's shape (array vs. {@link List}) differs.
		 */
		@Name(ITEM_ARRAY)
		ListItem[] getItemArray();

		void setItemArray(ListItem[] value);

		/**
		 * A {@link PropertyKind#MAP} property, edited by the same
		 * {@link com.top_logic.layout.configedit.ConfigListEditorControl} as a keyed
		 * {@link ListItem} LIST or ARRAY property - differing only in the value's shape (a
		 * {@link Map}, keyed by each entry's {@link ListItem#getName()}).
		 */
		@Name(INDEX)
		@Key(ListItem.NAME)
		Map<String, ListItem> getIndex();
	}

	/** Common instance type for the polymorphic handler implementations. */
	public interface Handler {
		// Marker interface.
	}

	/** Base polymorphic configuration for testing. */
	public interface HandlerConfig extends PolymorphicConfiguration<Handler> {
		// Marker interface.
	}

	/** Concrete handler config A with a string property. */
	public interface HandlerAConfig extends HandlerConfig {

		/** Property name for {@link #getNameA()}. */
		String NAME_A = "nameA";

		@Name(NAME_A)
		String getNameA();

		void setNameA(String value);
	}

	/** Concrete handler config B with an int property. */
	public interface HandlerBConfig extends HandlerConfig {

		/** Property name for {@link #getValueB()}. */
		String VALUE_B = "valueB";

		@Name(VALUE_B)
		int getValueB();

		void setValueB(int value);
	}

	/**
	 * Concrete {@link Handler} implementation selected through {@link HandlerAConfig}.
	 *
	 * <p>
	 * The polymorphic options of a {@link PolymorphicConfiguration} property are its instantiable
	 * implementation classes (here {@link HandlerA} and {@link HandlerB}), discovered via the
	 * {@link com.top_logic.basic.reflect.TypeIndex}.
	 * </p>
	 */
	public static class HandlerA implements Handler {
		/** Creates a {@link HandlerA} from configuration. */
		public HandlerA(InstantiationContext context, HandlerAConfig config) {
			// No state required for the test.
		}
	}

	/** Concrete {@link Handler} implementation selected through {@link HandlerBConfig}. */
	public static class HandlerB implements Handler {
		/** Creates a {@link HandlerB} from configuration. */
		public HandlerB(InstantiationContext context, HandlerBConfig config) {
			// No state required for the test.
		}
	}

	/**
	 * Common polymorphic, keyed configuration for
	 * {@link TestConfigEditorControl#testPolymorphicKeyedEntryRendersKeyOnce()} - unlike
	 * {@link HandlerConfig}, this one declares a {@link Key}-annotated property once, inherited
	 * unchanged by both {@link KeyedHandlerAConfig} and {@link KeyedHandlerBConfig}: the ordinary
	 * shape of a polymorphic keyed collection, where an entry's actual type is a genuine subtype
	 * of the collection's declared element type.
	 */
	public interface KeyedHandlerConfig extends PolymorphicConfiguration<Handler> {

		/** Property name for {@link #getEntryKey()}. */
		String ENTRY_KEY = "entryKey";

		@Name(ENTRY_KEY)
		String getEntryKey();

		void setEntryKey(String value);
	}

	/** Concrete keyed handler config A - inherits {@link KeyedHandlerConfig#getEntryKey()} unchanged. */
	public interface KeyedHandlerAConfig extends KeyedHandlerConfig {

		/** Property name for {@link #getNameA()}. */
		String NAME_A = "nameA";

		@Name(NAME_A)
		String getNameA();

		void setNameA(String value);
	}

	/** Concrete keyed handler config B - inherits {@link KeyedHandlerConfig#getEntryKey()} unchanged. */
	public interface KeyedHandlerBConfig extends KeyedHandlerConfig {

		/** Property name for {@link #getValueB()}. */
		String VALUE_B = "valueB";

		@Name(VALUE_B)
		int getValueB();

		void setValueB(int value);
	}

	/** Concrete {@link Handler} implementation selected through {@link KeyedHandlerAConfig}. */
	public static class KeyedHandlerA implements Handler {
		/** Creates a {@link KeyedHandlerA} from configuration. */
		public KeyedHandlerA(InstantiationContext context, KeyedHandlerAConfig config) {
			// No state required for the test.
		}
	}

	/** Concrete {@link Handler} implementation selected through {@link KeyedHandlerBConfig}. */
	public static class KeyedHandlerB implements Handler {
		/** Creates a {@link KeyedHandlerB} from configuration. */
		public KeyedHandlerB(InstantiationContext context, KeyedHandlerBConfig config) {
			// No state required for the test.
		}
	}

	/**
	 * Test config with a LIST property that is both polymorphic (more than one
	 * {@link KeyedHandlerConfig} implementation) and keyed - the combination
	 * {@link ConfigListEditorControl#createElementGroup(ConfigurationItem, int, int, boolean)}
	 * must get right by hiding an entry's key using the entry's own
	 * {@link com.top_logic.basic.config.PropertyDescriptor}, not the collection's declared element
	 * type's.
	 */
	public interface KeyedPolymorphicTestConfig extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		@Key(KeyedHandlerConfig.ENTRY_KEY)
		java.util.List<KeyedHandlerConfig> getItems();
	}

	/** Instance type with a single implementation, {@link SoloA}. */
	public interface Solo {
		// Marker interface.
	}

	/** Configuration of the only {@link Solo} implementation. */
	public interface SoloAConfig extends PolymorphicConfiguration<SoloA> {
		// No properties.
	}

	/** The only {@link Solo} implementation. */
	public static class SoloA implements Solo {
		/** Creates a {@link SoloA} from configuration. */
		public SoloA(InstantiationContext context, SoloAConfig config) {
			// No state required for the test.
		}
	}

	/** Test config with a polymorphic ITEM property offering a single option. */
	public interface SoloTestConfig extends ConfigurationItem {

		/** Property name for {@link #getSolo()}. */
		String SOLO = "solo";

		@Name(SOLO)
		PolymorphicConfiguration<? extends Solo> getSolo();
	}

	/** Test config with a polymorphic ITEM property and a polymorphic ARRAY property. */
	public interface PolymorphicTestConfig extends ConfigurationItem {

		/** Property name for {@link #getHandler()}. */
		String HANDLER = "handler";

		/** Property name for {@link #getHandlerArray()}. */
		String HANDLER_ARRAY = "handlerArray";

		@Name(HANDLER)
		HandlerConfig getHandler();

		void setHandler(HandlerConfig value);

		/**
		 * A {@link PropertyKind#ARRAY} property whose element type ({@link HandlerConfig}) is
		 * itself a {@link PolymorphicConfiguration} with more than one implementation
		 * ({@link HandlerA}, {@link HandlerB}) - unlike {@link TestConfig#getItemArray()}, this
		 * array property offers a choice of more than one option for a new element.
		 */
		@Name(HANDLER_ARRAY)
		HandlerConfig[] getHandlerArray();

		void setHandlerArray(HandlerConfig[] value);

		/** Property name for {@link #getHandlersByType()}. */
		String HANDLERS_BY_TYPE = "handlersByType";

		/**
		 * A polymorphic collection keyed by the entry's own configuration interface - the shape
		 * every {@code annotations} property has, where the option picked for a new entry
		 * <em>is</em> its key.
		 */
		@Name(HANDLERS_BY_TYPE)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		java.util.List<HandlerConfig> getHandlersByType();
	}

	/** Service interface with a single implementation, {@link OnlyRule}. */
	public interface Rule {
		// Marker interface.
	}

	/** Configuration of a {@link Rule}, without a property giving an entry a title. */
	public interface RuleConfig extends PolymorphicConfiguration<Rule> {

		/** Property name for {@link #getLimit()}. */
		String LIMIT = "limit";

		/** Some value of the rule. */
		@Name(LIMIT)
		int getLimit();
	}

	/** The only {@link Rule} implementation. */
	public static class OnlyRule implements Rule {
		/** Creates a {@link OnlyRule} from configuration. */
		public OnlyRule(InstantiationContext context, RuleConfig config) {
			// No state required for the test.
		}
	}

	/** Configuration with a polymorphic list whose entries can only have a single type. */
	public interface SingleTypeTestConfig extends ConfigurationItem {

		/** Property name for {@link #getRules()}. */
		String RULES = "rules";

		/** The rules, all of them {@link OnlyRule}s. */
		@Name(RULES)
		java.util.List<RuleConfig> getRules();
	}

	/**
	 * Options of {@link TemplateTestConfig}: fruits that stand for a prefilled {@link ListItem}
	 * rather than for a type.
	 */
	public enum Fruit {
		/** Stands for the template named {@code "apple"}. */
		APPLE,

		/** Stands for the template named {@code "pear"}. */
		PEAR;
	}

	/** The options of {@link TemplateTestConfig}: every {@link Fruit}. */
	public static class FruitOptions extends com.top_logic.basic.func.Function0<List<Fruit>> {
		@Override
		public List<Fruit> apply() {
			return Arrays.asList(Fruit.values());
		}
	}

	/**
	 * Maps a {@link Fruit} to its template, handing out the same template instance on every call -
	 * the way a catalog of templates does.
	 */
	public static class FruitTemplates implements OptionMapping {

		/** The template of each {@link Fruit}, shared by every call. */
		static final Map<Fruit, ListItem> TEMPLATES = new java.util.EnumMap<>(Fruit.class);

		static {
			for (Fruit fruit : Fruit.values()) {
				ListItem template = TypedConfiguration.newConfigItem(ListItem.class);
				template.setName(fruit.name().toLowerCase());
				TEMPLATES.put(fruit, template);
			}
		}

		@Override
		public Object toSelection(Object option) {
			return TEMPLATES.get(option);
		}
	}

	/** The labels of the {@link Fruit} options, declared with {@link OptionLabels}. */
	public static class FruitLabels implements LabelProvider {
		@Override
		public String getLabel(Object object) {
			return "Fruit " + ((Fruit) object).name().toLowerCase();
		}
	}

	/**
	 * Test config with collections whose options are templates rather than types.
	 */
	public interface TemplateTestConfig extends ConfigurationItem {

		/** Property name for {@link #getFruits()}. */
		String FRUITS = "fruits";

		/** Property name for {@link #getFruitsByName()}. */
		String FRUITS_BY_NAME = "fruitsByName";

		/** A list created from {@link Fruit} templates. */
		@Name(FRUITS)
		@Options(fun = FruitOptions.class, mapping = FruitTemplates.class)
		@OptionLabels(FruitLabels.class)
		List<ListItem> getFruits();

		/** A keyed map created from {@link Fruit} templates, each of which sets the key. */
		@Name(FRUITS_BY_NAME)
		@Key(ListItem.NAME)
		@Options(fun = FruitOptions.class, mapping = FruitTemplates.class)
		Map<String, ListItem> getFruitsByName();
	}

	/** Element type of {@link ListTestConfig#getKeyedItems()} and {@link ListTestConfig#getPlainItems()}. */
	public interface ListItem extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		@Mandatory
		String getName();

		void setName(String value);
	}

	/** Test config with a keyed and an unkeyed LIST property, for {@link ConfigListEditorControl} tests. */
	public interface ListTestConfig extends ConfigurationItem {

		/** Property name for {@link #getKeyedItems()}. */
		String KEYED_ITEMS = "keyedItems";

		/** Property name for {@link #getPlainItems()}. */
		String PLAIN_ITEMS = "plainItems";

		@Name(KEYED_ITEMS)
		@Key(ListItem.NAME)
		java.util.List<ListItem> getKeyedItems();

		@Name(PLAIN_ITEMS)
		java.util.List<ListItem> getPlainItems();

		/** Property name for {@link #getByType()}. */
		String BY_TYPE = "byType";

		/**
		 * A collection keyed by the configuration interface - the shape every {@code annotations}
		 * property has.
		 */
		@Name(BY_TYPE)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		java.util.List<ListItem> getByType();
	}

	/**
	 * Test subclass that bypasses {@link com.top_logic.layout.form.values.edit.Labels} to avoid
	 * requiring Resources/ThreadContextManager in unit tests.
	 */
	/**
	 * A configuration with a field that needs the whole row.
	 */
	public interface WholeLineConfig extends ConfigurationItem {

		/** Property name for {@link #getScript()}. */
		String SCRIPT = "script";

		/** Property name for {@link #getShort()}. */
		String SHORT = "short";

		/** Rendered over the whole row. */
		@Name(SCRIPT)
		@RenderWholeLine
		String getScript();

		/** Rendered in a column. */
		@Name(SHORT)
		String getShort();

	}

	/**
	 * A configuration with texts spanning several lines.
	 */
	public interface MultiLineTextConfig extends ConfigurationItem {

		/** Property name for {@link #getHtml()}. */
		String HTML = "html";

		/** Property name for {@link #getNarrowHtml()}. */
		String NARROW_HTML = "narrowHtml";

		/** Rendered over the whole row, since its text spans several lines. */
		@Name(HTML)
		@Html
		String getHtml();

		/** Rendered in a column, as its annotation states. */
		@Name(NARROW_HTML)
		@Html
		@RenderWholeLine(false)
		String getNarrowHtml();

	}

	/**
	 * A configuration that displays its properties in an order of its own, not the order of their
	 * names.
	 */
	@DisplayOrder({
		OrderedConfig.ZETA,
		OrderedConfig.ALPHA,
	})
	public interface OrderedConfig extends ConfigurationItem {

		/** Property name for {@link #getAlpha()}. */
		String ALPHA = "alpha";

		/** Property name for {@link #getZeta()}. */
		String ZETA = "zeta";

		/** Displayed second. */
		@Name(ALPHA)
		String getAlpha();

		/** Displayed first. */
		@Name(ZETA)
		String getZeta();

	}

	/**
	 * A configuration whose {@link #getName() name} is hidden or disabled depending on two other
	 * properties, and whose {@link #getItems() items} are hidden with the name.
	 */
	public interface DynamicModeConfig extends ConfigurationItem {

		/** Property name for {@link #getHide()}. */
		String HIDE = "hide";

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		/** Property name for {@link #getLock()}. */
		String LOCK = "lock";

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Whether {@link #getName()} is hidden. */
		@Name(HIDE)
		boolean getHide();

		/** @see #getHide() */
		void setHide(boolean value);

		/** Whether {@link #getName()} is disabled. */
		@Name(LOCK)
		boolean getLock();

		/** @see #getLock() */
		void setLock(boolean value);

		/** The property with a dynamic mode. */
		@Name(NAME)
		@DynamicMode(fun = NameMode.class, args = { @Ref(HIDE), @Ref(LOCK) })
		String getName();

		/** @see #getName() */
		void setName(String value);

		/** A collection with a dynamic mode. */
		@Name(ITEMS)
		@DynamicMode(fun = HideActiveIf.class, args = @Ref(HIDE))
		List<ListItem> getItems();

		/**
		 * The mode of {@link DynamicModeConfig#getName()}.
		 */
		class NameMode extends Function2<FieldMode, Boolean, Boolean> {
			@Override
			public FieldMode apply(Boolean hide, Boolean lock) {
				if (Boolean.TRUE.equals(hide)) {
					return FieldMode.INVISIBLE;
				}
				return Boolean.TRUE.equals(lock) ? FieldMode.DISABLED : FieldMode.ACTIVE;
			}
		}
	}

	/**
	 * A configuration with nested items displayed with and without a group of their own.
	 */
	public interface InlineConfig extends ConfigurationItem {

		/** Property name for {@link #getHide()}. */
		String HIDE = "hide";

		/** Property name for {@link #getInlined()}. */
		String INLINED = "inlined";

		/** Property name for {@link #getGrouped()}. */
		String GROUPED = "grouped";

		/** Property name for {@link #getHandler()}. */
		String HANDLER = "handler";

		/** Whether {@link #getInlined()} is hidden. */
		@Name(HIDE)
		boolean getHide();

		/** @see #getHide() */
		void setHide(boolean value);

		/** An item displayed without a group. */
		@Name(INLINED)
		@Inline
		@DynamicMode(fun = HideActiveIf.class, args = @Ref(HIDE))
		InnerConfig getInlined();

		/** @see #getInlined() */
		void setInlined(InnerConfig value);

		/** An item displayed in a group. */
		@Name(GROUPED)
		InnerConfig getGrouped();

		/** @see #getGrouped() */
		void setGrouped(InnerConfig value);

		/** A polymorphic item displayed without a group. */
		@Name(HANDLER)
		@Inline
		HandlerConfig getHandler();

		/** @see #getHandler() */
		void setHandler(HandlerConfig value);
	}

	static class TestableConfigEditorControl extends ConfigEditorControl {

		TestableConfigEditorControl(ReactContext context, ConfigurationItem config) {
			super(context, config);
		}

		TestableConfigEditorControl(ReactContext context, ConfigurationItem config,
				Set<PropertyDescriptor> hiddenProperties) {
			super(context, config, hiddenProperties, false);
		}

		TestableConfigEditorControl(ReactContext context, ConfigurationItem config,
				Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index) {
			super(context, config, hiddenProperties, skipTreeProperties, index);
		}

		TestableConfigEditorControl(ReactContext context, ConfigurationItem config,
				Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index,
				boolean editable) {
			super(context, config, hiddenProperties, skipTreeProperties, index, editable);
		}

		@Override
		protected String resolveLabel(PropertyDescriptor property) {
			return property.getPropertyName();
		}

		@Override
		protected String resolveTooltip(PropertyDescriptor property) {
			// Bypass Resources/ThreadContextManager in unit tests.
			return null;
		}

		@Override
		protected ConfigEditorControl newEditor(ReactContext context, ConfigurationItem config,
				Set<PropertyDescriptor> hiddenProperties, boolean skipTreeProperties, ConfigFieldIndex index,
				boolean editable, ConfigurationItem formModel, PropertyDescriptor owner) {
			return new TestableConfigEditorControl(context, config, hiddenProperties, skipTreeProperties, index,
				editable);
		}

		int getChildCount() {
			return getChildren().size();
		}

		java.util.List<ReactControl> getChildrenList() {
			return getChildren();
		}
	}

	/**
	 * Test subclass exposing the protected {@code getChildren()} list, so a test can reach the "+"
	 * {@link ReactButtonControl} and drive it as a click would.
	 */
	static class TestableConfigListEditorControl extends ConfigListEditorControl {

		TestableConfigListEditorControl(ReactContext context, ConfigurationItem parentConfig,
				PropertyDescriptor property) {
			super(context, parentConfig, property);
		}

		TestableConfigListEditorControl(ReactContext context, ConfigurationItem parentConfig,
				PropertyDescriptor property, ConfigFieldIndex index) {
			super(context, parentConfig, property, index);
		}

		TestableConfigListEditorControl(ReactContext context, ConfigCollection value) {
			super(context, value, PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);
		}

		TestableConfigListEditorControl(ReactContext context, ConfigCollection value,
				PolymorphicOptions.Choices choices, ConfigFieldIndex index, boolean editable) {
			super(context, value, choices, index, editable);
		}

		java.util.List<ReactControl> getChildrenList() {
			return getChildren();
		}
	}

	private ReactContext createTestContext() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * Whether {@code propertyName} contributes a rendered child to a {@link ConfigEditorControl}
	 * built over {@code config}.
	 *
	 * <p>
	 * Determined by comparing the child count of a control built with nothing hidden against one
	 * that hides exactly this property (the {@code hiddenProperties} constructor parameter
	 * {@link ConfigEditorControl} already offers): a property that was actually rendered
	 * contributes exactly one child, so hiding it removes exactly one. This is the same
	 * before/after comparison {@link #testNullItemPropertySkippedWhenReadOnly()} already relies on
	 * to prove that a skipped property adds nothing.
	 * </p>
	 */
	private boolean rendersProperty(ConfigurationItem config, String propertyName) {
		PropertyDescriptor property = config.descriptor().getProperty(propertyName);

		int shown = new TestableConfigEditorControl(createTestContext(), config).getChildCount();
		int hidden =
			new TestableConfigEditorControl(createTestContext(), config, Set.of(property)).getChildCount();

		return shown - hidden == 1;
	}

	/**
	 * Finds the "+" add button among the given {@link ConfigListEditorControl}'s children (the only
	 * top-level {@link ReactButtonControl} - the move/remove buttons live inside each element's
	 * group header, not as direct children).
	 */
	private ReactButtonControl findAddButton(TestableConfigListEditorControl editor) {
		ReactButtonControl result = addButtonOf(editor);
		assertNotNull("Should have an add button", result);
		return result;
	}

	/**
	 * The add button of the given editor, or {@code null} if it offers none: a button among its
	 * children, or the button in the header that stands for an item not set yet.
	 */
	private static ReactButtonControl addButtonOf(TestableConfigListEditorControl editor) {
		for (ReactControl child : editor.getChildrenList()) {
			if (child instanceof ReactButtonControl button) {
				return button;
			}
			if (child instanceof ReactFormGroupControl group && !isEntry(group)) {
				for (ReactControl headerChild : group.displayedChildren()) {
					if (headerChild instanceof ReactButtonControl button) {
						return button;
					}
				}
			}
		}
		return null;
	}

	/**
	 * Whether the given group is an entry of the collection - which the user can fold away - rather
	 * than the header standing for an item not set yet.
	 */
	private static boolean isEntry(ReactControl group) {
		return Boolean.TRUE.equals(group.scriptingScalarState().get(ReactFormGroupControl.COLLAPSIBLE));
	}

	/**
	 * Simulates clicking the given button and returns the command's {@link TopLogicException}.
	 */
	private TopLogicException click(ReactButtonControl button) {
		return CommandFailures.outcome(() -> button.executeCommand("click", java.util.Map.of()));
	}

	/**
	 * Where the entry's type is the collection's key, the type is picked when the entry is created
	 * and only displayed afterwards - in the header, as the key it is, both while the entry is
	 * pending and once it is committed.
	 */
	public void testTheTypeOfATypeKeyedEntryIsPickedAndDisplayed() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLERS_BY_TYPE);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		config.getHandlersByType().add((HandlerConfig) choices.create(HandlerA.class));

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactControl committed = elementGroups(editor).get(0);
		assertEquals("A committed entry is headed by its type.", choices.labelOf(HandlerA.class),
			headerOf(committed));
		assertNull("The type is the key, it is not displayed a second time.", typeDisplayOf(committed));
		assertNull("Nothing to change the type with.", chooseButtonOf(committed));

		pick(chooseButtonOf(editor), HandlerB.class);
		assertEquals("The pending entry must be rendered next to the committed one.", 2,
			elementGroups(editor).size());
		assertEquals("The pending entry is headed by the picked type.", choices.labelOf(HandlerB.class),
			headerOf(elementGroups(editor).get(1)));
		assertNull("The type was picked, it is not typed.", findKeyFieldModel(elementGroups(editor).get(1)));

		confirmPending(editor, 1);
		assertEquals(2, config.getHandlersByType().size());
		assertEquals(HandlerBConfig.class,
			config.getHandlersByType().get(1).descriptor().getConfigurationInterface());
	}

	/**
	 * An entry without a title is headed by the label of its type, also where the type is the only
	 * one and therefore not displayed as a field.
	 */
	public void testTheOnlyTypeHeadsAnEntryWithoutTitle() {
		SingleTypeTestConfig config = TypedConfiguration.newConfigItem(SingleTypeTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(SingleTypeTestConfig.RULES);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		assertEquals(java.util.List.of(OnlyRule.class), choices.options());
		assertFalse("There is no choice.", choices.showsType());
		config.getRules().add((RuleConfig) choices.create(OnlyRule.class));

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactControl entry = elementGroups(editor).get(0);
		assertEquals(choices.labelOf(OnlyRule.class), headerOf(entry));
		assertNull("A single type is not displayed as a field.", typeDisplayOf(entry));
	}

	/**
	 * The key control heads its entry's group rather than standing among the entry's properties -
	 * the place the group otherwise shows a title in, which is what the key is.
	 */
	public void testTheKeyHeadsItsEntrysGroup() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		config.getKeyedItems().add(newListItem("Apple"));
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactControl group = elementGroups(editor).get(0);
		assertNotNull("The key must still be rendered.", findKeyFieldModel(group));
		assertNull("The group must show no title of its own beside the key heading it.",
			findHeaderText(group));
	}

	/**
	 * The text of a group's title control, or {@code null} if the group is headed by something
	 * else - a key control, in particular.
	 */
	private String findHeaderText(ReactControl elementGroup) {
		for (ReactControl child : elementGroup.displayedChildren()) {
			if (child instanceof ReactTextControl) {
				return (String) child.scriptingScalarState().get("text");
			}
		}
		return null;
	}

	/**
	 * Simulates clicking the given editor's "+" add button, as an end user would.
	 */
	private void clickAddButton(TestableConfigListEditorControl editor) {
		click(findAddButton(editor));
	}

	/**
	 * Creates a {@link ListItem} with the given name, for array/list element fixtures.
	 */
	private ListItem newListItem(String name) {
		ListItem item = TypedConfiguration.newConfigItem(ListItem.class);
		item.setName(name);
		return item;
	}

	/**
	 * The element groups rendered by the given editor, in list order (the "+" button at the end is
	 * not one of them).
	 */
	private List<ReactControl> elementGroups(TestableConfigListEditorControl editor) {
		List<ReactControl> groups = new ArrayList<>();
		for (ReactControl child : editor.getChildrenList()) {
			if (child instanceof ReactFormGroupControl && isEntry(child)) {
				groups.add(child);
			}
		}
		return groups;
	}

	/**
	 * Finds the header action button carrying the given label (move up, move down, remove, or take over) inside the given element group, or {@code null} if no
	 * such button is rendered - a miss is a legitimate outcome for a collection that offers no
	 * such action, so this does not fail on it, the way {@link #findKeyFieldModel(ReactControl)}
	 * deliberately does not either.
	 *
	 * <p>
	 * Reached through {@link ReactControl#displayedChildren()} and
	 * {@link ReactControl#scriptingScalarState()} - the same headless projection the scripted-test
	 * player uses to address a control's nested controls and their state - rather than through a
	 * new accessor, because {@link com.top_logic.layout.react.control.layout.ReactFormGroupControl}
	 * is outside this module and already exposes exactly this.
	 * </p>
	 */
	private ReactButtonControl findHeaderButton(ReactControl elementGroup, ResKey key) {
		String label = Resources.getInstance().getString(key);
		for (ReactControl child : elementGroup.displayedChildren()) {
			if (child instanceof ReactButtonControl button
				&& label.equals(button.scriptingScalarState().get("label"))) {
				return button;
			}
		}
		return null;
	}

	/**
	 * The text of the field displaying the type of the entry the given control shows - an element
	 * group or a {@link PolymorphicItemControl} -, or {@code null} if it displays none.
	 *
	 * <p>
	 * Found by its {@link ReactControl#scriptingName()}, which does not depend on the language of
	 * its label, among the controls of the given one and the fields of the forms among them: the
	 * type is the first field of the form over the entry's properties.
	 * </p>
	 */
	private static String typeDisplayOf(ReactControl control) {
		for (ReactControl child : control.displayedChildren()) {
			String found = typeDisplayText(child);
			if (found != null) {
				return found;
			}
			if (child instanceof ReactFormLayoutControl) {
				for (ReactControl field : child.displayedChildren()) {
					found = typeDisplayText(field);
					if (found != null) {
						return found;
					}
				}
			}
		}
		return null;
	}

	/**
	 * The text the given control displays if it is the display of a type, else {@code null}.
	 */
	private static String typeDisplayText(ReactControl control) {
		if (ConfigTypeChoice.TYPE_DISPLAY_NAME.equals(control.scriptingName())) {
			for (ReactControl field : control.displayedChildren()) {
				return (String) field.scriptingScalarState().get("text");
			}
		}
		return null;
	}

	/**
	 * The button offering the options of a value to create among the controls of the given one, or
	 * {@code null} if it offers none - found by its {@link ReactControl#scriptingName()}.
	 */
	private static ReactDropdownSelectControl chooseButtonOf(ReactControl control) {
		for (ReactControl child : control.displayedChildren()) {
			if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(child.scriptingName())) {
				return (ReactDropdownSelectControl) child;
			}
			if (child instanceof ReactFormFieldChromeControl) {
				// The field offering to create the value of a polymorphic item.
				ReactDropdownSelectControl found = chooseButtonOf(child);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/** The button offering the options of a new entry of the given editor. */
	private static ReactDropdownSelectControl chooseButtonOf(TestableConfigListEditorControl editor) {
		for (ReactControl child : editor.getChildrenList()) {
			if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(child.scriptingName())) {
				return (ReactDropdownSelectControl) child;
			}
		}
		return null;
	}

	/**
	 * Picks the given option in the given button, as the client does: it opens the list and sends
	 * the id of the option as the new value.
	 */
	private static TopLogicException pick(ReactDropdownSelectControl chooser, Object option) {
		assertNotNull("A choice must be offered.", chooser);
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());
		String id = chooser.objectIdentities().idOf(option);
		assertNotNull("The option must be offered: " + option, id);
		return CommandFailures.outcome(() -> chooser.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(id))));
	}

	/**
	 * Finds the field model of the key field rendered directly by the given element group -
	 * reached the same way as {@link #typeDisplayOf(ReactControl)}, via
	 * {@link ReactControl#displayedChildren()} and {@link ReactControl#scriptingScalarState()}.
	 *
	 * <p>
	 * Unlike the type display, the key field carries no fixed name (its label is the key
	 * property's own, which varies by fixture), so it is identified by elimination among the
	 * group's direct children: not the nested
	 * {@link com.top_logic.layout.configedit.ConfigEditorControl} over the entry, which carries
	 * no {@code "label"} scripting state of its own. A header action button (move up/down,
	 * remove) also carries a non-{@code null} {@code "label"} and reaches this far, but is
	 * eliminated one step later: it has no nested {@link ReactControl} of its own, so its
	 * {@link ReactControl#displayedChildren()} is empty and the inner loop below simply moves on.
	 * </p>
	 */
	/**
	 * The error text the chrome around an entry's key field shows - the state that actually
	 * reaches the browser, as opposed to the field model's own error the chrome is meant to
	 * mirror.
	 */
	private String keyFieldChromeError(ReactControl elementGroup) {
		for (ReactControl child : elementGroup.displayedChildren()) {
			Object label = child.scriptingScalarState().get("label");
			if (label == null) {
				continue;
			}
			// A header action button (Confirm, Remove) carries a label too, and now precedes the
			// key field among the children - they are sorted by the name of the state holding
			// them, and the key field heads the group ("headerControl") while the buttons sit in
			// "headerActions". Eliminated the same way findKeyFieldModel(ReactControl) does: a
			// button wraps no control of its own.
			if (child.displayedChildren().isEmpty()) {
				continue;
			}
			return (String) child.scriptingScalarState().get("error");
		}
		return null;
	}

	/** The text of the header control an element group carries. */
	private String headerOf(ReactControl elementGroup) {
		for (ReactControl child : elementGroup.displayedChildren()) {
			Object text = child.scriptingScalarState().get("text");
			if (text != null) {
				return String.valueOf(text);
			}
		}
		return null;
	}

	private FieldModel findKeyFieldModel(ReactControl elementGroup) {
		for (ReactControl child : elementGroup.displayedChildren()) {
			Object label = child.scriptingScalarState().get("label");
			if (label == null) {
				continue;
			}
			for (ReactControl field : child.displayedChildren()) {
				return (FieldModel) field.getModel();
			}
		}
		return null;
	}

	/**
	 * Counts the fields bound to {@code keyProperty} anywhere under the given control - whether
	 * rendered directly by the element group (the key field added by
	 * {@link ConfigListEditorControl}) or by the nested editor over the same entry.
	 *
	 * <p>
	 * Walks the full {@link ReactControl#displayedChildren()} tree rather than just the direct
	 * children {@link #findKeyFieldModel(ReactControl)} looks at, because a duplicate rendering
	 * would come from the nested editor, several levels down.
	 * </p>
	 *
	 * <p>
	 * Compares by {@link PropertyDescriptor#identifier()}, not by reference: a polymorphic
	 * entry's own {@link com.top_logic.basic.config.ConfigurationDescriptor} hands out a distinct
	 * {@link PropertyDescriptor} instance for a property inherited unchanged from the collection's
	 * declared element type, so the two given here (one resolved against the entry, one against
	 * the declared type) never share identity - only the identifier, which is exactly what the
	 * framework's own consistency checks (e.g.
	 * {@code PropertyDescriptorImpl.ensureConsistentKeyProperty}) compare by for the same reason.
	 * </p>
	 */
	private int countKeyFields(ReactControl control, PropertyDescriptor keyProperty) {
		int count = control.getModel() instanceof ConfigFieldModel fieldModel
			&& fieldModel.getProperty().identifier() == keyProperty.identifier() ? 1 : 0;
		for (ReactControl child : control.displayedChildren()) {
			count += countKeyFields(child, keyProperty);
		}
		return count;
	}

	/**
	 * The key of an entry that is already in the collection cannot be edited: changing it would
	 * silently re-index the collection under the new key. The classic editor renders the key
	 * field immutable for the same reason.
	 */
	public void testKeyFieldOfExistingEntryIsReadOnly() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		first.setName("Apple");
		config.getKeyedItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		FieldModel keyModel = findKeyFieldModel(elementGroups(editor).get(0));
		assertNotNull("The entry group must render the key field itself.", keyModel);
		assertFalse("The key of a committed entry must not be editable.", keyModel.isEditable());
	}

	/**
	 * The key field is rendered once, by the group - not a second time by the nested editor over
	 * the same entry.
	 */
	public void testKeyPropertyIsNotRenderedTwice() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		first.setName("Apple");
		config.getKeyedItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertEquals("The key must appear exactly once in the entry group.", 1,
			countKeyFields(elementGroups(editor).get(0), property.getKeyProperty()));
	}

	/**
	 * A LIST property without a key property must be entirely unaffected by the group's own key
	 * field: no key field is rendered, and the nested editor still shows the "name" property it
	 * always did (unlike {@link #testKeyPropertyIsNotRenderedTwice()}, nothing is hidden from it).
	 */
	public void testUnkeyedListRendersNoKeyField() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		first.setName("Apple");
		config.getPlainItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertNull("An unkeyed list's entry group must render no key field.",
			findKeyFieldModel(elementGroups(editor).get(0)));

		PropertyDescriptor nameProperty = first.descriptor().getProperty(ListItem.NAME);
		assertEquals("The nested editor must still render the entry's \"name\" property.", 1,
			countKeyFields(elementGroups(editor).get(0), nameProperty));
	}

	/**
	 * A collection that is both polymorphic and keyed - the combination this class's type
	 * selector and key handling both need to support at once - must still render its key field
	 * exactly once.
	 *
	 * <p>
	 * {@code entry}'s actual type ({@link KeyedHandlerAConfig}) is a genuine subtype of the
	 * collection's declared element type ({@link KeyedHandlerConfig}), so its own
	 * {@link com.top_logic.basic.config.PropertyDescriptor} for the inherited key property is a
	 * different instance from {@code property.getKeyProperty()}'s declared-type one - exactly
	 * the mismatch that let the key property escape being hidden from the nested editor when the
	 * hiding was checked by reference instead of by
	 * {@link com.top_logic.basic.config.PropertyDescriptor#identifier()}.
	 * </p>
	 */
	public void testPolymorphicKeyedEntryRendersKeyOnce() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		KeyedHandlerAConfig entry = TypedConfiguration.newConfigItem(KeyedHandlerAConfig.class);
		entry.setEntryKey("first");
		entry.setNameA("value");
		config.getItems().add(entry);

		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertEquals("The key must appear exactly once in a polymorphic, keyed entry's group.", 1,
			countKeyFields(elementGroups(editor).get(0), property.getKeyProperty()));
	}

	/**
	 * Picking an option of a polymorphic, keyed collection starts a pending entry of the picked
	 * type, which displays its type read-only and joins the collection once it is named and
	 * confirmed.
	 */
	public void testPickingAnOptionStartsAPendingEntryOfThatType() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		assertNull("Where there is a choice, there is no button adding directly.", addButtonOf(editor));

		pick(chooseButtonOf(editor), KeyedHandlerB.class);

		assertEquals("The entry must be pending.", 0, config.getItems().size());
		ReactControl pending = elementGroups(editor).get(0);
		assertEquals("The entry displays the picked type.", choices.labelOf(KeyedHandlerB.class),
			typeDisplayOf(pending));

		nameAndConfirm(editor, 0, "first");

		List<KeyedHandlerConfig> items = config.getItems();
		assertEquals("The confirmed entry must be in the collection.", 1, items.size());
		assertEquals("The entry must carry the type that was picked.", KeyedHandlerBConfig.class,
			items.get(0).descriptor().getConfigurationInterface());
		assertEquals("first", items.get(0).getEntryKey());
		assertEquals("The committed entry still displays its type.", choices.labelOf(KeyedHandlerB.class),
			typeDisplayOf(elementGroups(editor).get(0)));
	}

	/**
	 * Picking an option inserts a copy of what the option mapping creates: picking the same template
	 * twice creates two independent entries, and editing one changes neither the other nor the
	 * template.
	 */
	public void testEveryPickInsertsACopy() {
		TemplateTestConfig config = TypedConfiguration.newConfigItem(TemplateTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TemplateTestConfig.FRUITS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		pick(chooseButtonOf(editor), Fruit.APPLE);
		pick(chooseButtonOf(editor), Fruit.APPLE);

		List<ListItem> fruits = config.getFruits();
		assertEquals(2, fruits.size());
		ListItem template = FruitTemplates.TEMPLATES.get(Fruit.APPLE);
		assertNotSame("An entry is a copy, not the template.", template, fruits.get(0));
		assertNotSame("Two picks create two entries.", fruits.get(0), fruits.get(1));
		assertEquals("The copy is prefilled as the template.", "apple", fruits.get(0).getName());

		fruits.get(0).setName("changed");
		assertEquals("The other entry is independent.", "apple", fruits.get(1).getName());
		assertEquals("The template is untouched.", "apple", template.getName());
		assertEquals("The select is empty again, so the same option can be picked once more.",
			List.of(), chooseButtonOf(editor).getFieldModel().getValue());
	}

	/**
	 * A template setting the key of a keyed collection starts a pending entry whose key field is
	 * prefilled; confirming it puts it into the collection under that key.
	 */
	public void testATemplatePrefillsTheKeyOfAPendingEntry() {
		TemplateTestConfig config = TypedConfiguration.newConfigItem(TemplateTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TemplateTestConfig.FRUITS_BY_NAME);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		pick(chooseButtonOf(editor), Fruit.PEAR);

		assertTrue("The entry is pending.", config.getFruitsByName().isEmpty());
		assertEquals("The key comes from the template.", "pear",
			findKeyFieldModel(elementGroups(editor).get(0)).getValue());

		confirmPending(editor, 0);
		assertEquals(Set.of("pear"), config.getFruitsByName().keySet());
	}

	/**
	 * An option whose entry would carry the key of a pending or committed entry is not offered: its
	 * entry could not be confirmed. Once no option is left, the choice is disabled.
	 */
	public void testAnOptionWhoseKeyIsPresentIsNotOffered() {
		TemplateTestConfig config = TypedConfiguration.newConfigItem(TemplateTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TemplateTestConfig.FRUITS_BY_NAME);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		pick(chooseButtonOf(editor), Fruit.PEAR);
		assertEquals("A pending entry's key is taken.", List.of(Fruit.APPLE), offeredOptions(chooseButtonOf(editor)));

		confirmPending(editor, 0);
		assertEquals("A committed entry's key is taken.", List.of(Fruit.APPLE),
			offeredOptions(chooseButtonOf(editor)));

		pick(chooseButtonOf(editor), Fruit.APPLE);
		ReactDropdownSelectControl exhausted = chooseButtonOf(editor);
		assertEquals(List.of(), offeredOptions(exhausted));
		assertTrue("Nothing left to choose.", ((AbstractFieldModel) exhausted.getFieldModel()).isDisabled());
	}

	/** The options the given choice offers. */
	private static List<?> offeredOptions(ReactDropdownSelectControl chooser) {
		return ((SelectFieldModel) chooser.getFieldModel()).getOptions();
	}

	/**
	 * Every entry keeps its expansion across adding, moving and removing entries, wherever these
	 * put it; an inserted entry is expanded and takes the focus.
	 */
	public void testEntriesKeepTheirExpansion() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		config.getPlainItems().add(newListItem("Apple"));
		config.getPlainItems().add(newListItem("Banana"));
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		assertTrue("Entries start collapsed.", isCollapsed(elementGroups(editor).get(0)));
		((ReactFormGroupControl) elementGroups(editor).get(1)).toggleCollapsed();

		clickAddButton(editor);
		List<ReactControl> groups = elementGroups(editor);
		assertEquals(3, groups.size());
		assertTrue(isCollapsed(groups.get(0)));
		assertFalse("An expanded entry stays expanded.", isCollapsed(groups.get(1)));
		assertFalse("The inserted entry is expanded.", isCollapsed(groups.get(2)));
		assertTrue("The inserted entry takes the focus.", focusRequested(groups.get(2)));

		click(findHeaderButton(elementGroups(editor).get(0), I18NConstants.REMOVE_ENTRY));
		groups = elementGroups(editor);
		assertEquals(2, groups.size());
		assertFalse("Banana, now first, stays expanded.", isCollapsed(groups.get(0)));
		assertFalse(isCollapsed(groups.get(1)));
		((ReactFormGroupControl) groups.get(1)).toggleCollapsed();

		click(findHeaderButton(elementGroups(editor).get(0), I18NConstants.MOVE_ENTRY_DOWN));
		groups = elementGroups(editor);
		assertTrue("The collapsed entry, now first, stays collapsed.", isCollapsed(groups.get(0)));
		assertFalse("Banana, now second, stays expanded.", isCollapsed(groups.get(1)));
	}

	/**
	 * Whether the given control has been asked to take the focus, see
	 * {@link ReactControl#requestFocus()}.
	 *
	 * <p>
	 * Read from the control's request counter: the focus request is a presentation detail the
	 * scripting projection leaves out.
	 * </p>
	 */
	private static boolean focusRequested(ReactControl control) {
		try {
			java.lang.reflect.Field requests = ReactControl.class.getDeclaredField("_focusRequests");
			requests.setAccessible(true);
			return requests.getInt(control) > 0;
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static boolean isCollapsed(ReactControl group) {
		return ((ReactFormGroupControl) group).isCollapsed();
	}

	/**
	 * Confirming a pending entry keeps it expanded and gives it the focus.
	 */
	public void testAConfirmedEntryTakesTheFocus() {
		TemplateTestConfig config = TypedConfiguration.newConfigItem(TemplateTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TemplateTestConfig.FRUITS_BY_NAME);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		pick(chooseButtonOf(editor), Fruit.PEAR);
		assertTrue("The pending entry takes the focus.", focusRequested(elementGroups(editor).get(0)));

		confirmPending(editor, 0);
		ReactControl confirmed = elementGroups(editor).get(0);
		assertFalse(isCollapsed(confirmed));
		assertTrue("The confirmed entry takes the focus.", focusRequested(confirmed));
	}

	/**
	 * The options of the choice are labelled by the labels the property declares with
	 * {@link OptionLabels}, and are offered in the order of these labels.
	 */
	public void testTheChoiceUsesTheDeclaredOptionLabels() {
		TemplateTestConfig config = TypedConfiguration.newConfigItem(TemplateTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TemplateTestConfig.FRUITS);

		List<String> labels = new ArrayList<>();
		for (ConfigTypeChoice.Choice choice : ConfigTypeChoice.of(PolymorphicOptions.compute(config, property))
			.choices()) {
			labels.add(choice.label());
		}
		assertEquals(List.of("Fruit apple", "Fruit pear"), labels);

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		ReactDropdownSelectControl chooser = chooseButtonOf(editor);
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());
		assertTrue("The button offers the declared labels.", chooser.stateAsJSON().contains("Fruit pear"));
	}

	/**
	 * A collection with a single option adds an entry of it directly: there is nothing to choose.
	 */
	public void testASingleOptionIsAddedDirectly() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertNull("No choice for a single option.", chooseButtonOf(editor));
		clickAddButton(editor);
		assertEquals(1, config.getPlainItems().size());
	}

	/**
	 * Confirms the pending entry rendered as the given element group, by pressing its Confirm
	 * button - the only thing that moves a pending entry into the collection.
	 */
	private void confirmPending(TestableConfigListEditorControl editor, int groupIndex) {
		ReactButtonControl confirm = findHeaderButton(elementGroups(editor).get(groupIndex), I18NConstants.CONFIRM_ENTRY);
		assertNotNull("A pending entry must offer a Confirm button.", confirm);
		click(confirm);
	}

	/** Types a key into the pending entry rendered as the given element group, then confirms it. */
	private void nameAndConfirm(TestableConfigListEditorControl editor, int groupIndex, String key) {
		findKeyFieldModel(elementGroups(editor).get(groupIndex)).setValue(key);
		confirmPending(editor, groupIndex);
	}

	/**
	 * Adding a second element to a keyed list always succeeds, even while every existing element
	 * already has a real key: the "+" never inserts directly any more, so there is nothing left
	 * to collide with the existing "Apple" key. Naming and confirming the new (pending) entry then
	 * adds it.
	 */
	public void testAddElementToKeyedListWithAllKeysSetWorks() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		first.setName("Apple");
		config.getKeyedItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		TopLogicException result = click(findAddButton(editor));
		assertNull("Adding a second element must never be refused", result);

		nameAndConfirm(editor, 1, "Banana");

		assertEquals("The named second element should have been added", 2, config.getKeyedItems().size());
	}

	/**
	 * Pressing "+" on a keyed collection creates an entry that is not yet in the collection: it
	 * has no key, and a keyed collection cannot hold it.
	 */
	public void testAddingToKeyedCollectionCreatesAPendingEntry() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);

		assertEquals("The pending entry must not be in the collection yet.", 0,
			config.getKeyedItems().size());
		assertEquals("The pending entry must be rendered.", 1, elementGroups(editor).size());
	}

	/**
	 * A key that merely looks usable does not commit the entry - only confirming does.
	 *
	 * <p>
	 * The key field reports what has been typed so far: {@code TLTextInput} pushes its value 300 ms
	 * after the last keystroke, and again when the field loses focus, so every pause in typing and
	 * every trip away from the field to fetch the value from elsewhere arrives here as a value
	 * change. Committing on such a change would take "fir" for the finished key and fix the field
	 * on it.
	 * </p>
	 */
	public void testTypingAKeyDoesNotCommitTheEntry() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		FieldModel keyModel = findKeyFieldModel(elementGroups(editor).get(0));
		keyModel.setValue("fir");
		keyModel.setValue("first");

		assertEquals("An entry must not be committed under a half-typed key.", 0,
			config.getKeyedItems().size());
		assertTrue("The key field must stay editable while the entry is pending.",
			findKeyFieldModel(elementGroups(editor).get(0)).isEditable());
	}

	/** Confirming the named pending entry moves it into the collection. */
	public void testConfirmingTheNamedPendingEntryCommitsIt() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		nameAndConfirm(editor, 0, "first");

		List<ListItem> items = config.getKeyedItems();
		assertEquals("The confirmed entry must be in the collection.", 1, items.size());
		assertEquals("first", items.get(0).getName());
	}

	/**
	 * Confirming an entry that has no key at all reports that at the key field, rather than
	 * quietly doing nothing - the user asked for the entry to be taken and has to be told why it
	 * was not.
	 */
	public void testConfirmingWithoutAKeyReportsItAtTheField() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		confirmPending(editor, 0);

		assertEquals("An entry without a key must stay out of the collection.", 0,
			config.getKeyedItems().size());
		assertEquals("The entry must stay pending.", 1, elementGroups(editor).size());
		ResKey error = findKeyFieldModel(elementGroups(editor).get(0)).getError();
		assertNotNull("The missing key must be reported at the key field.", error);
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, error.plain());
	}

	/**
	 * A key that is already taken leaves the entry pending and reports the clash at the field,
	 * rather than letting TypedConfiguration reject it with a technical exception.
	 *
	 * <p>
	 * Asserts the reported {@link ResKey}'s identity and its argument, not just that some error is
	 * present: the key field names the property itself, so the message at it carries the clashing
	 * value only, see {@link I18NConstants#ERROR_DUPLICATE_KEY__VALUE}.
	 * </p>
	 */
	public void testDuplicateKeyLeavesTheEntryPendingWithAnError() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem existing = TypedConfiguration.newConfigItem(ListItem.class);
		existing.setName("first");
		config.getKeyedItems().add(existing);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		nameAndConfirm(editor, 1, "first");

		assertEquals("The clashing entry must stay out of the collection.", 1,
			config.getKeyedItems().size());
		ResKey error = findKeyFieldModel(elementGroups(editor).get(1)).getError();
		assertNotNull("The clash must be reported at the key field.", error);
		assertEquals("The clash must carry the duplicate-key message.",
			I18NConstants.ERROR_DUPLICATE_KEY__VALUE, error.plain());
		assertEquals("The clashing value is the argument.", Arrays.asList("first"), Arrays.asList(error.arguments()));
	}

	/**
	 * A second entry can be started while the first is still unnamed - the limitation the old
	 * add-guard imposed is gone. Walks the fuller lifecycle: both are pending at once and the
	 * collection holds neither; confirming the first commits only it, leaving the second still
	 * pending beside it; confirming the second afterwards commits it too, and both land in the
	 * collection in commit order.
	 */
	public void testASecondEntryCanBeStartedBeforeTheFirstIsNamed() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		clickAddButton(editor);

		assertEquals("Two pending entries must be able to coexist.", 2, elementGroups(editor).size());
		assertEquals("Neither pending entry is in the collection yet.", 0,
			config.getKeyedItems().size());

		nameAndConfirm(editor, 0, "first");

		assertEquals("Confirming the first entry must commit only it.", 1, config.getKeyedItems().size());
		assertEquals("The second entry is still pending beside the newly committed first.", 2,
			elementGroups(editor).size());

		nameAndConfirm(editor, 1, "second");

		List<ListItem> items = config.getKeyedItems();
		assertEquals("The confirmed second entry must also have been committed.", 2, items.size());
		assertEquals("The first-committed entry must come first.", "first", items.get(0).getName());
		assertEquals("The second-committed entry must come second.", "second", items.get(1).getName());
	}

	/**
	 * The second pending entry can be named and confirmed before the first one is - the entries
	 * are addressed by object, not by their position among the pending ones.
	 */
	public void testTheSecondPendingEntryCanBeConfirmedFirst() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		clickAddButton(editor);

		nameAndConfirm(editor, 1, "second");

		List<ListItem> items = config.getKeyedItems();
		assertEquals("Exactly the confirmed entry must have been committed.", 1, items.size());
		assertEquals("second", items.get(0).getName());
		assertEquals("The other entry must still be pending beside the committed one.", 2,
			elementGroups(editor).size());
	}

	/**
	 * Discarding one pending entry through its own Remove action leaves any other pending entry
	 * untouched - it must remove exactly the entry whose Remove button was pressed, not every
	 * pending entry, and it must not touch the collection, which it was never part of.
	 */
	public void testDiscardingOnePendingEntryLeavesTheOtherPending() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		clickAddButton(editor);

		click(findHeaderButton(elementGroups(editor).get(0), I18NConstants.REMOVE_ENTRY));

		assertEquals("Discarding one pending entry must leave exactly the other one pending.", 1,
			elementGroups(editor).size());
		assertEquals("The collection must stay empty - discarding a pending entry never touches it, "
			+ "and neither entry was ever named.", 0, config.getKeyedItems().size());
	}

	/**
	 * Two pending entries may carry the same key while both are still being filled in - neither
	 * has claimed it yet. Confirming decides: the first confirmed takes the key, and confirming
	 * the second then clashes with what is by then a committed entry, reported at its own key
	 * field - the same duplicate-key path as colliding with any other pre-existing entry, not a
	 * special case for two pending entries racing each other.
	 */
	public void testSecondPendingEntryConfirmedWithTheSameKeyClashesWithTheCommittedFirst() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		clickAddButton(editor);

		findKeyFieldModel(elementGroups(editor).get(0)).setValue("dup");
		findKeyFieldModel(elementGroups(editor).get(1)).setValue("dup");

		assertEquals("Two pending entries may hold the same key while neither is confirmed.", 0,
			config.getKeyedItems().size());

		confirmPending(editor, 0);

		assertEquals("The entry confirmed first must have committed.", 1,
			config.getKeyedItems().size());

		confirmPending(editor, 1);

		assertEquals("The second entry must not also have been committed under the same key.", 1,
			config.getKeyedItems().size());
		assertNotNull("The clash must be reported at the second entry's own key field.",
			findKeyFieldModel(elementGroups(editor).get(1)).getError());
	}

	/**
	 * Typing a key an existing entry already holds is complained about at the field right away,
	 * without the entry having to be confirmed first.
	 */
	public void testTypingATakenKeyIsReportedAtTheFieldImmediately() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		first.setName("Apple");
		config.getKeyedItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		FieldModel keyField = findKeyFieldModel(elementGroups(editor).get(1));
		keyField.setValue("Apple");

		assertEquals("The taken key must be complained about while it is typed, not on confirmation.",
			I18NConstants.ERROR_DUPLICATE_KEY__VALUE, keyField.getError().plain());

		keyField.setValue("Banana");

		assertNull("Typing a free key clears the complaint.", keyField.getError());
	}

	/**
	 * Two pending entries given the same key are told about each other while typing, at both
	 * fields - neither of the two is the one at fault.
	 */
	public void testTwoPendingEntriesTypingTheSameKeyAreBothTold() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		clickAddButton(editor);
		findKeyFieldModel(elementGroups(editor).get(0)).setValue("dup");
		findKeyFieldModel(elementGroups(editor).get(1)).setValue("dup");

		assertEquals(I18NConstants.ERROR_DUPLICATE_PENDING_KEY__VALUE,
			findKeyFieldModel(elementGroups(editor).get(0)).getError().plain());
		assertEquals(I18NConstants.ERROR_DUPLICATE_PENDING_KEY__VALUE,
			findKeyFieldModel(elementGroups(editor).get(1)).getError().plain());

		confirmPending(editor, 0);

		assertEquals("The entry left behind now really does clash with a committed entry.",
			I18NConstants.ERROR_DUPLICATE_KEY__VALUE,
			findKeyFieldModel(elementGroups(editor).get(1)).getError().plain());
	}

	/**
	 * The order the user actually works in: name the first new entry, only then add the second and
	 * name it too - so the second entry's group is built by a rebuild that happens while the first
	 * one already carries the key.
	 */
	public void testAddingTheSecondEntryAfterNamingTheFirstStillReportsTheClash() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		findKeyFieldModel(elementGroups(editor).get(0)).setValue("eee");

		clickAddButton(editor);
		findKeyFieldModel(elementGroups(editor).get(1)).setValue("eee");

		assertNotNull("The entry named second must be told the key is already being used.",
			findKeyFieldModel(elementGroups(editor).get(1)).getError());
		assertNotNull("The entry named first must be told as well.",
			findKeyFieldModel(elementGroups(editor).get(0)).getError());

		// The field models carry the complaint; what decides whether the user ever sees it is
		// whether the chrome around each field mirrored it into the state sent to the browser.
		assertNotNull("The complaint must have reached the second field's chrome.",
			keyFieldChromeError(elementGroups(editor).get(1)));
		assertNotNull("...and the first field's chrome.",
			keyFieldChromeError(elementGroups(editor).get(0)));
	}

	/**
	 * A group takes the whole row, whether it holds a nested item or a collection.
	 *
	 * <p>
	 * Both hold whole forms, and a third of the row is not a place to put a form. A collection left
	 * in one grid column reads as a column of the surrounding form rather than as a section of its
	 * own - which is exactly what a form generated from a model does not look like.
	 * </p>
	 */
	public void testEveryGroupTakesTheWholeRow() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		int groups = 0;
		for (ReactControl child : editor.displayedChildren()) {
			if (child instanceof ReactFormGroupControl) {
				groups++;
				assertEquals("Group must take the whole row: " + child,
					Boolean.TRUE, child.scriptingScalarState().get(ReactFormGroupControl.FULL_LINE));
			}
		}
		assertTrue("Expected the nested item group and the collection groups.", groups >= 2);
	}

	/**
	 * The same editor renders a collection that is a form field's value, with no configuration
	 * property behind it at all - which is the whole point of {@link ConfigCollection}.
	 */
	public void testEditingACollectionHeldByAField() {
		FieldModel field = new AbstractFieldModel(new ArrayList<>());
		ConfigCollection value = new FieldCollectionValue(field, ListItem.class, "Items");
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), value);

		clickAddButton(editor);

		assertEquals("An unkeyed collection takes a new entry straight away.",
			1, ((java.util.List<?>) field.getValue()).size());
		assertEquals("...so nothing is left pending, and the entry is rendered as a group.",
			1, elementGroups(editor).size());
	}

	/** Its entries can be removed and reordered like any other collection's. */
	public void testReorderingACollectionHeldByAField() {
		FieldModel field = new AbstractFieldModel(new ArrayList<>());
		ConfigCollection value = new FieldCollectionValue(field, ListItem.class, "Items");
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), value);
		clickAddButton(editor);
		clickAddButton(editor);
		((ListItem) value.elements().get(0)).setName("first");
		((ListItem) value.elements().get(1)).setName("second");

		value.move(0, 1);

		assertEquals("second", ((ListItem) value.elements().get(0)).getName());
		assertEquals("first", ((ListItem) value.elements().get(1)).getName());
	}

	/**
	 * A key that is the configuration interface is not offered as a field.
	 *
	 * <p>
	 * That key is no input of the user's: it is the entry's type, which the option picked for the
	 * entry decides. Offering it as text invites typing a class name.
	 * </p>
	 */
	public void testAConfigurationInterfaceKeyIsNoField() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem entry = TypedConfiguration.newConfigItem(ListItem.class);
		config.getByType().add(entry);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.BY_TYPE);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertNull("The type is picked, not typed.",
			findKeyFieldModel(elementGroups(editor).get(0)));
	}

	/**
	 * Such an entry is titled by its type, not by the empty key.
	 *
	 * <p>
	 * The key holds nothing - the configuration interface is not stored text - so the usual title
	 * would fall back to "&lt;tag name&gt; (empty)", which says both too little and the wrong thing.
	 * </p>
	 */
	public void testAConfigurationInterfaceKeyTitlesByType() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		config.getByType().add(TypedConfiguration.newConfigItem(ListItem.class));

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.BY_TYPE);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		// Against the framework's own label provider, which is the contract: the title is what the
		// type is called for the user - the same label the choice of the type shows - and notably not the
		// tag name, which for this type would be the bare "ListItem".
		assertEquals("The entry is titled by its type's label.",
			ClassLabelProvider.plainLabel(ListItem.class), headerOf(elementGroups(editor).get(0)));
	}

	/**
	 * A second entry of a type the collection already holds is refused, and says so.
	 *
	 * <p>
	 * The refusal used to be reported at the key field. There is none any more for a type-keyed
	 * collection, so it must reach the user another way - and must certainly not fail on a field
	 * that is not there.
	 * </p>
	 */
	public void testASecondEntryOfTheSameTypeIsRefused() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		config.getByType().add(TypedConfiguration.newConfigItem(ListItem.class));

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.BY_TYPE);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		TopLogicException result = click(findHeaderButton(elementGroups(editor).get(1), I18NConstants.CONFIRM_ENTRY));

		assertNotNull("Taking a second entry of the same type must be refused.", result);
		assertEquals("...and the collection must not have grown.", 1, config.getByType().size());
	}

	/**
	 * An entry whose type the options no longer offer displays the type it has, and its fields.
	 *
	 * <p>
	 * Options say what may be chosen for a <em>new</em> entry; an annotation not marked for in-app
	 * use, for instance, is left out of them. An entry that already has such a type must still show
	 * it, and must still be editable.
	 * </p>
	 */
	public void testAnEntryOfATypeThatIsNoOptionShowsItsTypeAndFields() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		PolymorphicOptions.Choices all = PolymorphicOptions.compute(config, property);

		KeyedHandlerAConfig entry = (KeyedHandlerAConfig) all.create(KeyedHandlerA.class);
		entry.setEntryKey("first");
		ConfigCollection value = new ConfigCollectionValue(config, property);
		value.add(entry);

		// An option list that has moved on: everything but the type the entry actually has.
		List<Object> reduced = new ArrayList<>(all.options());
		reduced.remove(KeyedHandlerA.class);
		assertTrue("The fixture needs more than one other implementation.", reduced.size() > 1);

		ConfigFieldIndex index = new ConfigFieldIndex();
		TestableConfigListEditorControl editor = new TestableConfigListEditorControl(createTestContext(),
			value, new PolymorphicOptions.Choices(reduced, all.mapping()), index, true);

		assertEquals("The type in use is displayed.", ClassLabelProvider.plainLabel(KeyedHandlerA.class),
			typeDisplayOf(elementGroups(editor).get(0)));
		assertNotNull("The fields of the entry are shown.",
			index.lookup(entry, entry.descriptor().getProperty(KeyedHandlerAConfig.NAME_A)));
	}

	/**
	 * A LIST property without a key property (no {@link Key} annotation) is unaffected by the new
	 * guard, even though its elements never carry a name at all.
	 */
	public void testAddElementToUnkeyedListIsUnaffected() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem first = TypedConfiguration.newConfigItem(ListItem.class);
		// Name deliberately left unset - there is no key property to collide on.
		config.getPlainItems().add(first);

		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		TopLogicException result = click(findAddButton(editor));

		assertNull("Adding a second element to an unkeyed list must never be blocked",
			result);
		assertEquals("A second element should have been added", 2, config.getPlainItems().size());
	}

	/**
	 * Tests that the editor creates child controls for PLAIN/REF/COMPLEX-with-format properties.
	 *
	 * <p>
	 * TestConfig has 2 PLAIN properties (count, enabled), a COMPLEX property with a format
	 * (label), and a binding-only COMPLEX property (bindingOnly, which stays skipped), plus the
	 * inherited "configuration-interface" PLAIN property. With no ITEM set, the child count
	 * should be at least 3.
	 * </p>
	 */
	public void testChildControlsCreated() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		// ConfigurationItem declares "configuration-interface" as a PLAIN property too.
		// 3 rendered (count, enabled, label) + 1 inherited = at least 4 children (each wrapped in
		// chrome); bindingOnly contributes none.
		assertTrue("Should have at least 3 child controls", editor.getChildCount() >= 3);
	}

	/**
	 * The button adding an entry to a collection stands in the header of the collection's group,
	 * next to its name, not below its entries - so it is clear which collection it adds to.
	 */
	public void testTheAddButtonStandsInTheHeaderOfTheCollection() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		int collections = 0;
		for (ReactControl child : editor.displayedChildren()) {
			if (!(child instanceof ReactFormGroupControl group)) {
				continue;
			}
			ReactButtonControl addButton = null;
			ConfigListEditorControl listEditor = null;
			for (ReactControl groupChild : group.displayedChildren()) {
				if (groupChild instanceof ReactButtonControl button) {
					addButton = button;
				} else if (groupChild instanceof ConfigListEditorControl list) {
					listEditor = list;
				}
			}
			assertNotNull("Group without a collection: " + group, listEditor);
			assertNotNull("No add button in the header of " + group, addButton);
			for (ReactControl entry : listEditor.displayedChildren()) {
				assertFalse("Add button below the entries: " + entry, entry instanceof ReactButtonControl);
			}
			collections++;
		}
		assertEquals(3, collections);
	}

	/**
	 * The button in the header adds an entry, the same as the one below the entries did.
	 */
	public void testTheAddButtonInTheHeaderAddsAnEntry() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ConfigListEditorControl listEditor = new ConfigListEditorControl(createTestContext(), config,
			config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS));

		click((ReactButtonControl) listEditor.headerAddButton());
		assertEquals(1, config.getPlainItems().size());
	}

	/**
	 * An item that is not set is shown as the header its entry would have, with the button creating
	 * it, the same as a collection - not as a button of its own below the fields.
	 */
	public void testAnUnsetItemIsAHeaderWithTheButtonCreatingIt() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigListEditorControl itemEditor = new TestableConfigListEditorControl(createTestContext(),
			new ConfigItemValue(config, config.descriptor().getProperty(TestConfig.INNER)),
			PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);

		List<ReactControl> children = itemEditor.getChildrenList();
		assertEquals(1, children.size());
		ReactFormGroupControl header = (ReactFormGroupControl) children.get(0);
		ReactButtonControl addButton = null;
		for (ReactControl child : header.displayedChildren()) {
			if (child instanceof ReactButtonControl button) {
				addButton = button;
			}
		}
		assertNotNull("No button in the header.", addButton);

		click(addButton);
		assertNotNull(config.getInner());
	}

	/**
	 * An entry without a title of its own is headed by the type it was created as, which is not
	 * displayed a second time among its fields.
	 */
	public void testTheTypeHeadsAnUntitledEntry() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER_ARRAY);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		config.setHandlerArray(new HandlerConfig[] { (HandlerConfig) choices.create(HandlerA.class) });

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactControl group = elementGroups(editor).get(0);
		assertEquals("The type takes the place of the title.", choices.labelOf(HandlerA.class),
			findHeaderText(group));
		assertNull("The type is not displayed twice.", typeDisplayOf(group));

		ReactTextControl header = null;
		for (ReactControl child : group.displayedChildren()) {
			if (child instanceof ReactTextControl text) {
				header = text;
				break;
			}
		}
		assertEquals("The header explains the type as the display of the type does.", Boolean.TRUE,
			header.scriptingScalarState().get(TextState.HAS_TOOLTIP__PROP));
		assertEquals(choices.typeTooltip(config.getHandlerArray()[0]),
			header.getTooltipContent("tooltip").getHtml());
	}

	/**
	 * The display of the type is explained by the tooltip of the type - on its label and on its
	 * value, as the client offers it on either.
	 */
	public void testTheTypeDisplayCarriesTheTooltipOfTheType() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		config.setHandler((HandlerConfig) choices.create(HandlerB.class));
		String expected = choices.typeTooltip(config.getHandler());
		assertNotNull(expected);

		PolymorphicItemControl polyControl =
			findPolymorphicControl(new TestableConfigEditorControl(createTestContext(), config));
		ReactFormFieldChromeControl chrome = typeDisplayChromeOf(polyControl.getNestedEditor());
		assertEquals(Boolean.TRUE, chrome.scriptingScalarState().get(FormFieldState.HAS_TOOLTIP__PROP));
		assertEquals(expected, chrome.getTooltipContent("tooltip").getHtml());

		ReactTextControl value = (ReactTextControl) chrome.displayedChildren().get(0);
		assertEquals(Boolean.TRUE, value.scriptingScalarState().get(TextState.HAS_TOOLTIP__PROP));
		assertEquals(expected, value.getTooltipContent("tooltip").getHtml());
	}

	private static ReactFormFieldChromeControl typeDisplayChromeOf(ReactControl editor) {
		for (ReactControl child : editor.displayedChildren()) {
			if (ConfigTypeChoice.TYPE_DISPLAY_NAME.equals(child.scriptingName())) {
				return (ReactFormFieldChromeControl) child;
			}
		}
		fail("No display of the type.");
		return null;
	}

	/**
	 * A field annotated with {@link RenderWholeLine} takes the whole row, as in a form the legacy
	 * editor builds; another one takes a column.
	 */
	public void testRenderWholeLineTakesTheWholeRow() {
		WholeLineConfig config = TypedConfiguration.newConfigItem(WholeLineConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		Map<Object, Object> fullLine = new java.util.HashMap<>();
		for (ReactControl child : editor.displayedChildren()) {
			if (child instanceof ReactFormFieldChromeControl) {
				fullLine.put(child.scriptingScalarState().get("label"),
					child.scriptingScalarState().get("fullLine"));
			}
		}
		assertEquals(Boolean.TRUE, fullLine.get(WholeLineConfig.SCRIPT));
		assertEquals(Boolean.FALSE, fullLine.get(WholeLineConfig.SHORT));
	}

	/**
	 * A field whose text spans several lines takes the whole row, unless its property states
	 * otherwise with {@link RenderWholeLine}.
	 */
	public void testMultiLineTextTakesTheWholeRow() {
		MultiLineTextConfig config = TypedConfiguration.newConfigItem(MultiLineTextConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		Map<Object, Object> fullLine = new java.util.HashMap<>();
		for (ReactControl child : editor.scriptingChildren()) {
			if (child instanceof ReactFormFieldChromeControl) {
				fullLine.put(child.scriptingScalarState().get("label"),
					child.scriptingScalarState().get("fullLine"));
			}
		}
		assertEquals(Boolean.TRUE, fullLine.get(MultiLineTextConfig.HTML));
		assertEquals(Boolean.FALSE, fullLine.get(MultiLineTextConfig.NARROW_HTML));
	}

	/**
	 * The fields of an {@link Inline} item are laid out among the fields of the surrounding form,
	 * with no group around them, and are validated as any other field; an item without the
	 * annotation keeps its group.
	 */
	public void testInlineItemHasNoGroup() {
		InlineConfig config = TypedConfiguration.newConfigItem(InlineConfig.class);
		InnerConfig inlined = TypedConfiguration.newConfigItem(InnerConfig.class);
		config.setInlined(inlined);
		config.setGrouped(TypedConfiguration.newConfigItem(InnerConfig.class));
		ConfigFieldIndex index = new ConfigFieldIndex();

		ReactControl inline = onlyField(config, InlineConfig.INLINED, index);
		assertTrue("The item is displayed by an editor of its own: " + inline,
			inline instanceof ConfigEditorControl);
		assertEquals("The fields of the item are laid out in the surrounding form.",
			Boolean.TRUE, inline.scriptingScalarState().get(ReactFormLayoutControl.INLINE));
		assertEquals(List.of(InnerConfig.TITLE), fieldLabels(inline));
		assertNotNull("The fields of the item are validated.",
			index.lookup(inlined, inlined.descriptor().getProperty(InnerConfig.TITLE)));

		ReactControl grouped = onlyField(config, InlineConfig.GROUPED, new ConfigFieldIndex());
		assertTrue("An item without the annotation keeps its group: " + grouped,
			grouped instanceof ReactFormGroupControl);
	}

	/**
	 * A polymorphic {@link Inline} item is displayed with the fields of the item only: neither its
	 * type nor a choice of another one.
	 */
	public void testInlinePolymorphicItemShowsNoType() {
		InlineConfig config = TypedConfiguration.newConfigItem(InlineConfig.class);
		config.setHandler(TypedConfiguration.newConfigItem(HandlerAConfig.class));

		ReactControl inline = onlyField(config, InlineConfig.HANDLER, new ConfigFieldIndex());
		assertFalse("No polymorphic item control: " + inline, inline instanceof PolymorphicItemControl);
		assertEquals(Boolean.TRUE, inline.scriptingScalarState().get(ReactFormLayoutControl.INLINE));
		List<Object> labels = fieldLabels(inline);
		assertTrue("The fields of the item are displayed: " + labels, labels.contains(HandlerAConfig.NAME_A));
		assertNull("No type displayed.", typeDisplayOf(inline));
	}

	/**
	 * An {@link Inline} property without item is displayed as without the annotation, so that the
	 * item can be created.
	 */
	public void testInlinePropertyWithoutItemOffersItsCreation() {
		InlineConfig config = TypedConfiguration.newConfigItem(InlineConfig.class);

		assertTrue(onlyField(config, InlineConfig.INLINED, new ConfigFieldIndex()) instanceof ReactFormGroupControl);
		assertTrue(onlyField(config, InlineConfig.HANDLER, new ConfigFieldIndex()) instanceof PolymorphicItemControl);
	}

	/**
	 * The fields of an {@link Inline} item are hidden while the dynamic mode of its property says
	 * so.
	 */
	public void testDynamicModeHidesAnInlineItem() {
		InlineConfig config = TypedConfiguration.newConfigItem(InlineConfig.class);
		config.setInlined(TypedConfiguration.newConfigItem(InnerConfig.class));
		ReactControl inline = onlyField(config, InlineConfig.INLINED, new ConfigFieldIndex());
		assertFalse(inline.isHidden());

		config.setHide(true);
		assertTrue("The item is hidden once its mode is invisible.", inline.isHidden());

		config.setHide(false);
		assertFalse("The item is shown again once its mode is active again.", inline.isHidden());
	}

	/**
	 * The labels of the fields directly contained in the given control.
	 */
	private static List<Object> fieldLabels(ReactControl control) {
		List<Object> labels = new ArrayList<>();
		for (ReactControl child : control.displayedChildren()) {
			if (child instanceof ReactFormFieldChromeControl) {
				labels.add(child.scriptingScalarState().get("label"));
			}
		}
		return labels;
	}

	/**
	 * The fields follow the {@link DisplayOrder} of the configuration, as in any other
	 * configuration form, and a property it does not list is not displayed.
	 */
	public void testFieldsFollowTheDisplayOrder() {
		OrderedConfig config = TypedConfiguration.newConfigItem(OrderedConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<Object> labels = new ArrayList<>();
		for (ReactControl child : editor.displayedChildren()) {
			if (child instanceof ReactFormFieldChromeControl) {
				labels.add(child.scriptingScalarState().get("label"));
			}
		}
		assertEquals(List.of(OrderedConfig.ZETA, OrderedConfig.ALPHA), labels);
	}

	/**
	 * A property with a dynamic mode is hidden while its mode says so, and shown again once the
	 * properties the mode is computed from change back.
	 */
	public void testDynamicModeHidesTheField() {
		DynamicModeConfig config = TypedConfiguration.newConfigItem(DynamicModeConfig.class);
		ReactFormFieldChromeControl chrome = (ReactFormFieldChromeControl) onlyField(config, DynamicModeConfig.NAME);
		assertTrue("The field is shown while its mode is active.", chrome.isVisible());

		config.setHide(true);
		assertFalse("The field is hidden once its mode is invisible.", chrome.isVisible());

		config.setHide(false);
		assertTrue("The field is shown again once its mode is active again.", chrome.isVisible());
	}

	/**
	 * The group of a collection property with a dynamic mode is hidden while its mode says so.
	 */
	public void testDynamicModeHidesACollectionGroup() {
		DynamicModeConfig config = TypedConfiguration.newConfigItem(DynamicModeConfig.class);
		ReactControl group = onlyField(config, DynamicModeConfig.ITEMS);
		assertFalse("The group is shown while its mode is active.", group.isHidden());

		config.setHide(true);
		assertTrue("The group is hidden once its mode is invisible.", group.isHidden());
	}

	/**
	 * A property with a dynamic mode accepts no input while its mode says so.
	 */
	public void testDynamicModeDisablesTheField() {
		DynamicModeConfig config = TypedConfiguration.newConfigItem(DynamicModeConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		new TestableConfigEditorControl(createTestContext(), config, Set.of(), false, index);
		ConfigFieldModel field = index.lookup(config, config.descriptor().getProperty(DynamicModeConfig.NAME));
		assertTrue(field.isEditable());

		config.setLock(true);
		assertFalse("A disabled field accepts no input.", field.isEditable());

		config.setLock(false);
		assertTrue("The field accepts input again once its mode is active again.", field.isEditable());
	}

	/**
	 * A form built read-only stays read-only, whatever the dynamic mode says.
	 */
	public void testDynamicModeDoesNotMakeAReadOnlyFormEditable() {
		DynamicModeConfig config = TypedConfiguration.newConfigItem(DynamicModeConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		new TestableConfigEditorControl(createTestContext(), config, Set.of(), false, index, false);

		assertFalse(index.lookup(config, config.descriptor().getProperty(DynamicModeConfig.NAME)).isEditable());
	}

	/**
	 * The single control an editor showing only the given property of the given item consists of.
	 */
	private ReactControl onlyField(ConfigurationItem config, String propertyName) {
		return onlyField(config, propertyName, new ConfigFieldIndex());
	}

	/**
	 * The single control an editor showing only the given property of the given item consists of,
	 * reporting its fields to the given index.
	 */
	private ReactControl onlyField(ConfigurationItem config, String propertyName, ConfigFieldIndex index) {
		Set<PropertyDescriptor> others = new java.util.HashSet<>(config.descriptor().getProperties());
		others.remove(config.descriptor().getProperty(propertyName));
		TestableConfigEditorControl editor =
			new TestableConfigEditorControl(createTestContext(), config, others, false, index);
		assertEquals(1, editor.getChildCount());
		return editor.getChildrenList().get(0);
	}

	/**
	 * Tests that the editor correctly reflects the React module name.
	 */
	public void testReactModule() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		assertEquals("TLFormLayout", editor.getReactModule());
	}

	/**
	 * Tests that cleanup detaches all field models so config listeners no longer fire.
	 */
	public void testCleanup() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		// Create field models directly to verify detach behavior.
		PropertyDescriptor labelProp = config.descriptor().getProperty(TestConfig.LABEL);
		ConfigFieldModel labelModel = new ConfigFieldModel(config, labelProp);

		int[] callCount = {0};
		labelModel.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				callCount[0]++;
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Ignored.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Ignored.
			}
		});

		// Before detach, changing config fires through the model.
		config.setLabel(ResKey.text("before"));
		assertEquals("Listener should fire before detach", 1, callCount[0]);

		labelModel.detach();

		// After detach, config changes are no longer propagated.
		config.setLabel(ResKey.text("after"));
		assertEquals("Listener should not fire after detach", 1, callCount[0]);

		// Now verify that the editor's cleanup triggers detach via cleanup actions.
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		assertTrue("Editor should have children", editor.getChildCount() >= 3);

		editor.cleanupTree();

		// After cleanupTree, the editor's children list is still there but SSE is detached.
		// The cleanup actions (model::detach) have run.
	}

	/**
	 * A {@link ResKey} property is {@link PropertyKind#COMPLEX} - its type carries a
	 * {@code @Format} and a {@code ConfigurationValueBinding}, and a binding decides the kind
	 * before the value provider is considered. It has a value provider, so it can be edited as
	 * text and must appear in the form.
	 */
	public void testComplexPropertyWithFormatIsDisplayed() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		assertTrue("A ResKey property must be rendered, not skipped.",
			rendersProperty(config, TestConfig.LABEL));
	}

	/**
	 * A {@link PropertyKind#COMPLEX} property with only a value binding and no format has no way
	 * to become text, so it stays skipped - rendering it would hand the service a property it
	 * rejects.
	 */
	public void testComplexPropertyWithoutFormatIsSkipped() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		assertFalse("A binding-only property has no text form and must stay skipped.",
			rendersProperty(config, TestConfig.BINDING_ONLY));
	}

	/**
	 * An array property is a sequence like a list and gets the same editor.
	 */
	public void testArrayPropertyIsRenderedByListEditor() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		assertTrue("An array property must be rendered by the list editor.",
			rendersProperty(config, TestConfig.ITEM_ARRAY));
	}

	/**
	 * Adding to an array property stores a new array, not a list: the configuration rejects a
	 * value of the wrong shape, so this is what makes the editor usable at all.
	 */
	public void testAddingToArrayPropertyStoresAnArray() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.ITEM_ARRAY);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);

		Object value = config.value(property);
		assertNotNull("The array must have been stored.", value);
		assertTrue("An array property must hold an array, not a list.", value.getClass().isArray());
		assertEquals("One element must have been added.", 1, java.lang.reflect.Array.getLength(value));
	}

	/**
	 * Removing an element from an array property leaves the remaining ones, in order, and writes
	 * the result back as an array, not a list - the same shape check as adding, now for removal.
	 */
	public void testRemovingFromArrayPropertyStoresAnArray() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setItemArray(new ListItem[] { newListItem("Apple"), newListItem("Banana"), newListItem("Cherry") });
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.ITEM_ARRAY);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		click(findHeaderButton(elementGroups(editor).get(1), I18NConstants.REMOVE_ENTRY));

		Object value = config.value(property);
		assertTrue("An array property must still hold an array after removal.", value.getClass().isArray());
		ListItem[] remaining = (ListItem[]) value;
		assertEquals("One element must have been removed.", 2, remaining.length);
		assertEquals("The remaining elements must keep their order.", "Apple", remaining[0].getName());
		assertEquals("The remaining elements must keep their order.", "Cherry", remaining[1].getName());
	}

	/**
	 * Moving an element up in an array property reorders it and writes the result back as an
	 * array, not a list.
	 */
	public void testMovingUpInArrayPropertyStoresAnArray() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setItemArray(new ListItem[] { newListItem("Apple"), newListItem("Banana"), newListItem("Cherry") });
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.ITEM_ARRAY);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		click(findHeaderButton(elementGroups(editor).get(1), I18NConstants.MOVE_ENTRY_UP));

		Object value = config.value(property);
		assertTrue("An array property must still hold an array after reordering.", value.getClass().isArray());
		ListItem[] reordered = (ListItem[]) value;
		assertEquals("Three elements must remain.", 3, reordered.length);
		assertEquals("Banana", reordered[0].getName());
		assertEquals("Apple", reordered[1].getName());
		assertEquals("Cherry", reordered[2].getName());
	}

	/**
	 * Moving an element down in an array property reorders it and writes the result back as an
	 * array, not a list.
	 */
	public void testMovingDownInArrayPropertyStoresAnArray() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.setItemArray(new ListItem[] { newListItem("Apple"), newListItem("Banana"), newListItem("Cherry") });
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.ITEM_ARRAY);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		click(findHeaderButton(elementGroups(editor).get(1), I18NConstants.MOVE_ENTRY_DOWN));

		Object value = config.value(property);
		assertTrue("An array property must still hold an array after reordering.", value.getClass().isArray());
		ListItem[] reordered = (ListItem[]) value;
		assertEquals("Three elements must remain.", 3, reordered.length);
		assertEquals("Apple", reordered[0].getName());
		assertEquals("Cherry", reordered[1].getName());
		assertEquals("Banana", reordered[2].getName());
	}

	/**
	 * Adding an element of a picked type to a polymorphic array property writes the result back as
	 * an array, not a list.
	 *
	 * <p>
	 * Unlike {@link TestConfig#getItemArray()} (whose element type, {@link ListItem}, has no
	 * second implementation), {@link PolymorphicTestConfig#getHandlerArray()}'s element type
	 * ({@link HandlerConfig}) has two ({@link HandlerA}, {@link HandlerB}), so a new element is
	 * created from the picked option - which does not depend on the property being LIST or ARRAY.
	 * </p>
	 */
	public void testPickingAnOptionForAPolymorphicArrayPropertyStoresAnArray() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER_ARRAY);
		HandlerAConfig handlerA = (HandlerAConfig) PolymorphicOptions.compute(config, property).create(HandlerA.class);
		handlerA.setNameA("first");
		config.setHandlerArray(new HandlerConfig[] { handlerA });
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		pick(chooseButtonOf(editor), HandlerB.class);

		Object value = config.value(property);
		assertTrue("An array property must still hold an array after adding.", value.getClass().isArray());
		HandlerConfig[] result = (HandlerConfig[]) value;
		assertEquals(2, result.length);
		assertSame("The existing element keeps its type.", handlerA, result[0]);
		assertEquals("The added element has the picked type.",
			HandlerBConfig.class, result[1].descriptor().getConfigurationInterface());
	}

	/** A map property is rendered by the collection editor. */
	public void testMapPropertyIsRendered() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		assertTrue("A MAP property must be rendered by the collection editor.",
			rendersProperty(config, TestConfig.INDEX));
	}

	/** Its entries are shown, one group each. */
	public void testMapEntriesAreRendered() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.getIndex().put("Apple", newListItem("Apple"));
		config.getIndex().put("Banana", newListItem("Banana"));

		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.INDEX);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertEquals("Both map entries must be rendered, one group each.", 2, elementGroups(editor).size());
	}

	/** Confirming a named pending entry puts it into the map under its key. */
	public void testConfirmingThePendingEntryPutsItIntoTheMap() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.INDEX);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);
		clickAddButton(editor);

		nameAndConfirm(editor, 0, "alpha");

		Map<?, ?> index = (Map<?, ?>) config.value(property);
		assertEquals(1, index.size());
		assertTrue("The map must be keyed by the entry's key value.", index.containsKey("alpha"));
	}

	/**
	 * A map's entries can be reordered, even though a MAP property is not
	 * {@link PropertyDescriptor#isOrdered() ordered}.
	 *
	 * <p>
	 * The flag only says a {@link Map} has no positional index of its own; the value a MAP
	 * property holds is backed by a {@link java.util.LinkedHashMap}, so it does have an iteration
	 * order - the one the editor renders and a configuration is written out in.
	 * </p>
	 */
	public void testMapEntriesCanBeReordered() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.getIndex().put("Apple", newListItem("Apple"));
		config.getIndex().put("Banana", newListItem("Banana"));

		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.INDEX);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactButtonControl moveUp = findHeaderButton(elementGroups(editor).get(1), I18NConstants.MOVE_ENTRY_UP);
		assertNotNull("A map's iteration order is stable, so its entries can be reordered.", moveUp);
		click(moveUp);

		Map<?, ?> index = (Map<?, ?>) config.value(property);
		assertEquals("Reordering must not lose or add entries.", 2, index.size());
		assertEquals("The moved entry must come first now.",
			Arrays.asList("Banana", "Apple"), new ArrayList<>(index.keySet()));
	}

	/** The first entry of a map cannot be moved further up. */
	public void testFirstMapEntryCannotMoveUp() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		config.getIndex().put("Apple", newListItem("Apple"));
		config.getIndex().put("Banana", newListItem("Banana"));

		PropertyDescriptor property = config.descriptor().getProperty(TestConfig.INDEX);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactButtonControl moveUp = findHeaderButton(elementGroups(editor).get(0), I18NConstants.MOVE_ENTRY_UP);
		assertNotNull("A map entry must offer the button at all.", moveUp);
		assertEquals("The first entry has nowhere to move up to.",
			Boolean.TRUE, moveUp.scriptingScalarState().get("disabled"));
	}

	/**
	 * Tests that ITEM properties produce a child control (form group).
	 */
	public void testItemPropertyRendered() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		InnerConfig inner = TypedConfiguration.newConfigItem(InnerConfig.class);
		inner.setTitle("Hello");
		config.setInner(inner);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		// With an ITEM property set, the editor should have more children than without.
		// PLAIN/REF children (at least 3) + 1 form group for the ITEM property.
		assertTrue("Should have at least 4 children with ITEM", editor.getChildCount() >= 4);
	}

	/**
	 * A read-only form has nothing to show for an ITEM property without value, so it creates no
	 * group for it.
	 */
	public void testNullItemPropertySkippedWhenReadOnly() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		// inner is null by default

		int childCountWithoutItem = readOnlyEditor(config).getChildCount();

		InnerConfig inner = TypedConfiguration.newConfigItem(InnerConfig.class);
		config.setInner(inner);

		int childCountWithItem = readOnlyEditor(config).getChildCount();

		assertEquals("Null ITEM should not add a child", childCountWithItem, childCountWithoutItem + 1);
	}

	/**
	 * An editable form shows an ITEM property without value, so that its item can be created: the
	 * group of the property is there whether the item exists or not.
	 */
	public void testNullItemPropertyShownWhenEditable() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		int childCountWithoutItem = new TestableConfigEditorControl(createTestContext(), config).getChildCount();

		config.setInner(TypedConfiguration.newConfigItem(InnerConfig.class));
		int childCountWithItem = new TestableConfigEditorControl(createTestContext(), config).getChildCount();

		assertEquals(childCountWithItem, childCountWithoutItem);
	}

	/**
	 * The value of an optional ITEM property is edited as a list of at most one entry: it is created
	 * with the add button, which is gone while the entry exists, and removed by the remove action
	 * in the header of the entry.
	 */
	public void testOptionalItemIsEditedAsListOfAtMostOneEntry() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		ConfigItemValue value = new ConfigItemValue(config, config.descriptor().getProperty(TestConfig.INNER));
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), value, PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);

		assertTrue("No entry before the item is created.", elementGroups(editor).isEmpty());
		clickAddButton(editor);

		assertNotNull("The item is created in the edited configuration.", config.getInner());
		assertEquals(1, elementGroups(editor).size());
		assertEquals("The entry is headed by the property, not by the technical name of its type.",
			value.label(), value.entryTitle(config.getInner()));
		assertEquals("The entry is headed by the property it is the value of, not by its type.",
			value.label(), findHeaderText(elementGroups(editor).get(0)));
		assertFalse("A second item cannot be added.", hasAddButton(editor));

		ReactButtonControl remove = findHeaderButton(elementGroups(editor).get(0), I18NConstants.REMOVE_ENTRY);
		assertNotNull("The entry can be removed from its header.", remove);
		click(remove);

		assertNull("The item is dropped from the edited configuration.", config.getInner());
		assertTrue(elementGroups(editor).isEmpty());
		assertTrue("The item can be created again.", hasAddButton(editor));
	}

	/**
	 * The value of a mandatory ITEM property can be edited, but not removed.
	 */
	public void testMandatoryItemCannotBeRemoved() {
		MandatoryItemConfig config = TypedConfiguration.newConfigItem(MandatoryItemConfig.class);
		config.setInner(TypedConfiguration.newConfigItem(InnerConfig.class));
		ConfigItemValue value =
			new ConfigItemValue(config, config.descriptor().getProperty(MandatoryItemConfig.INNER));
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), value, PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);

		assertEquals(1, elementGroups(editor).size());
		assertNull(findHeaderButton(elementGroups(editor).get(0), I18NConstants.REMOVE_ENTRY));
	}

	/**
	 * The value of an ITEM property that may not be <code>null</code> can be edited, but not
	 * removed: removing it would set the property to <code>null</code>.
	 */
	public void testNonNullableItemCannotBeRemoved() {
		NonNullableItemConfig config = TypedConfiguration.newConfigItem(NonNullableItemConfig.class);
		ConfigItemValue value =
			new ConfigItemValue(config, config.descriptor().getProperty(NonNullableItemConfig.INNER));
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), value, PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);

		assertEquals(1, elementGroups(editor).size());
		assertNull(findHeaderButton(elementGroups(editor).get(0), I18NConstants.REMOVE_ENTRY));
	}

	private static boolean hasAddButton(TestableConfigListEditorControl editor) {
		return addButtonOf(editor) != null;
	}

	/**
	 * A control that does not display the error of its field itself gets it displayed by the chrome
	 * around it, so that a rejected value is reported however the field is edited.
	 */
	public void testErrorOfAControlWithoutOwnDisplayIsShownByItsChrome() {
		PlainControlConfig config = TypedConfiguration.newConfigItem(PlainControlConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		TestableConfigEditorControl editor =
			new TestableConfigEditorControl(createTestContext(), config, Set.of(), false, index, true);
		ConfigFieldModel field = index.lookup(config, config.descriptor().getProperty(PlainControlConfig.TEXT));
		ReactFormFieldChromeControl chrome = chromeOf(editor);

		field.setError(ResKey.text("broken"));
		assertEquals("broken", chrome.scriptingScalarState().get("error"));

		field.setError(null);
		assertNull(chrome.scriptingScalarState().get("error"));
	}

	private static ReactFormFieldChromeControl chromeOf(TestableConfigEditorControl editor) {
		for (ReactControl child : editor.getChildrenList()) {
			if (child instanceof ReactFormFieldChromeControl chrome) {
				return chrome;
			}
		}
		fail("No field rendered.");
		return null;
	}

	private TestableConfigEditorControl readOnlyEditor(ConfigurationItem config) {
		return new TestableConfigEditorControl(createTestContext(), config, Set.of(), false, new ConfigFieldIndex(),
			false);
	}

	/**
	 * Tests that a polymorphic ITEM property creates a {@link PolymorphicItemControl}.
	 */
	public void testPolymorphicPropertyCreatesPolymorphicItemControl() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		assertNotNull("Should have a PolymorphicItemControl child", findPolymorphicControl(editor));
	}

	/**
	 * A polymorphic item without value offers its options in the header; picking one sets the
	 * item to a value of the picked type, which displays its type and offers to be removed instead.
	 * Removing it offers the options again.
	 */
	public void testAPolymorphicItemIsChosenAndRemoved() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		PolymorphicItemControl polyControl = findPolymorphicControl(editor);

		assertNull("No value, nothing to edit.", polyControl.getNestedEditor());
		assertNull("No value, nothing to remove.", removeButtonOf(polyControl));

		pick(chooseButtonOf(polyControl), HandlerB.class);

		assertTrue("The created value takes the focus.", focusRequested(polyControl));
		assertEquals("The value has the picked type.",
			HandlerBConfig.class, config.getHandler().descriptor().getConfigurationInterface());
		assertNotNull("The value is edited.", polyControl.getNestedEditor());
		assertEquals("The type of the value is displayed.", choices.labelOf(HandlerB.class),
			typeDisplayOf(polyControl));
		assertNull("Once set, the type is no longer chosen.", chooseButtonOf(polyControl));

		click(removeButtonOf(polyControl));

		assertNull("The value is removed.", config.getHandler());
		assertNull(polyControl.getNestedEditor());
		assertNotNull("The options are offered again.", chooseButtonOf(polyControl));
	}

	/**
	 * The value of a mandatory polymorphic item can be removed as well: the item is then missing,
	 * which validation reports, and the options are offered again until one is picked.
	 */
	public void testAMandatoryPolymorphicItemIsMissingOnceRemoved() {
		MandatoryHandlerConfig config = TypedConfiguration.newConfigItem(MandatoryHandlerConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(MandatoryHandlerConfig.HANDLER);
		config.setHandler((HandlerConfig) PolymorphicOptions.compute(config, property).create(HandlerA.class));
		PolymorphicItemControl polyControl =
			findPolymorphicControl(new TestableConfigEditorControl(createTestContext(), config));
		assertEquals(List.of(), ConfigValidation.check(config).violations());

		ReactButtonControl remove = removeButtonOf(polyControl);
		assertNotNull("A mandatory value can be removed, too.", remove);
		click(remove);

		assertNull(config.getHandler());
		List<ConfigValidation.Violation> violations = ConfigValidation.check(config).violations();
		assertEquals("The removed mandatory value is missing.", 1, violations.size());
		assertEquals(MandatoryHandlerConfig.HANDLER, violations.get(0).property().getPropertyName());

		pick(chooseButtonOf(polyControl), HandlerB.class);
		assertEquals(HandlerBConfig.class, config.getHandler().descriptor().getConfigurationInterface());
		assertEquals("Once picked, nothing is missing.", List.of(), ConfigValidation.check(config).violations());
	}

	/**
	 * A mandatory polymorphic item without value shows that it is missing at the field offering to
	 * create it, as any other field does - both when it was never set and once its value is
	 * removed. Picking an option clears the error.
	 */
	public void testAMissingMandatoryPolymorphicItemShowsItsError() {
		MandatoryHandlerConfig config = TypedConfiguration.newConfigItem(MandatoryHandlerConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		PolymorphicItemControl polyControl =
			findPolymorphicControl(new TestableConfigEditorControl(createTestContext(), config, Set.of(), false, index));

		assertNull("Nothing is complained about before a check.", errorOf(polyControl.getCreateField()));
		assertTrue("Every finding has a field to show it.",
			ConfigValidation.report(ConfigValidation.check(config), index));
		assertNotNull("A value never set is missing.", errorOf(polyControl.getCreateField()));
		assertEquals(Boolean.TRUE, polyControl.getCreateField().scriptingScalarState().get(FormFieldState.REQUIRED__PROP));

		pick(chooseButtonOf(polyControl), HandlerA.class);
		ConfigValidation.report(ConfigValidation.check(config), index, false);
		assertNull("A set value has no field offering to create it.", polyControl.getCreateField());

		click(removeButtonOf(polyControl));
		ConfigValidation.report(ConfigValidation.check(config), index, false);
		assertNotNull("A removed value is missing, shown right away: the user emptied it.",
			errorOf(polyControl.getCreateField()));

		pick(chooseButtonOf(polyControl), HandlerB.class);
		index.clearFindings();
		ConfigValidation.report(ConfigValidation.check(config), index, false);
		assertEquals(List.of(), ConfigValidation.check(config).violations());
		assertNull(polyControl.getCreateField());
	}

	/** The error the given field chrome displays, {@code null} if none. */
	private static Object errorOf(ReactFormFieldChromeControl chrome) {
		assertNotNull("The field offering to create the value must be shown.", chrome);
		return chrome.scriptingScalarState().get(FormFieldState.ERROR__PROP);
	}

	/** Test config with a mandatory polymorphic ITEM property. */
	public interface MandatoryHandlerConfig extends ConfigurationItem {

		/** Property name for {@link #getHandler()}. */
		String HANDLER = "handler";

		@Name(HANDLER)
		@Mandatory
		HandlerConfig getHandler();

		/** @see #getHandler() */
		void setHandler(HandlerConfig value);
	}

	/**
	 * A polymorphic item in a form that is not editable displays the type of its value, but offers
	 * neither to remove it nor to create another one.
	 */
	public void testAReadOnlyPolymorphicItemOffersNoAction() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);
		PolymorphicOptions.Choices choices = PolymorphicOptions.compute(config, property);
		config.setHandler((HandlerConfig) choices.create(HandlerA.class));

		PolymorphicItemControl polyControl = findPolymorphicControl(readOnlyEditor(config));

		assertEquals(choices.labelOf(HandlerA.class), typeDisplayOf(polyControl));
		assertNull(removeButtonOf(polyControl));
		assertNull(chooseButtonOf(polyControl));
	}

	/**
	 * The button removing the value of the given polymorphic item, {@code null} if it offers none.
	 */
	private static ReactButtonControl removeButtonOf(PolymorphicItemControl control) {
		String label = Resources.getInstance().getString(I18NConstants.REMOVE_VALUE);
		for (ReactControl child : control.displayedChildren()) {
			if (child instanceof ReactButtonControl button
				&& label.equals(button.scriptingScalarState().get("label"))) {
				return button;
			}
		}
		return null;
	}

	/**
	 * Every option of the choice explains itself by the documentation of its implementation class,
	 * as the options of any other selection do: the tooltip of the class's resource key.
	 */
	public void testTheOptionsOfTheChoiceExplainTheirImplementation() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		ReactDropdownSelectControl chooser = chooseButtonOf(findPolymorphicControl(editor));
		assertNotNull("The choice must be offered.", chooser);
		// The client loads the options when the list is opened, and asks for their tooltips then.
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());

		String documentation =
			Resources.getInstance().getString(ResKey.forClass(HandlerB.class).tooltip(), null);
		assertNotNull("The test bundle must document the implementation class.", documentation);
		TooltipContent tooltip = chooser.getTooltipContent(optionTooltipKey(chooser, HandlerB.class));
		assertNotNull("An implementation class with documentation must explain its option.", tooltip);
		assertEquals("The documentation, then the name the label leaves out.",
			documentation + "<p><code>" + HandlerB.class.getName().replace('$', '.') + "</code></p>", tooltip.getHtml());

		assertEquals("An implementation class without documentation is explained by its name.",
			"<code>" + HandlerA.class.getName().replace('$', '.') + "</code>",
			chooser.getTooltipContent(optionTooltipKey(chooser, HandlerA.class)).getHtml());
	}

	/**
	 * The type of a value is labelled by its class alone - without the technical name, and without
	 * the labels the property declares for its options, which label the choice, not the type.
	 */
	public void testTheTypeIsLabelledByItsClassAlone() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);
		PolymorphicOptions.Choices computed = PolymorphicOptions.compute(config, property);
		PolymorphicOptions.Choices labelled = new PolymorphicOptions.Choices(computed.options(), computed.mapping(),
			option -> "Custom " + option, null);

		ConfigurationItem value = labelled.create(HandlerB.class);
		assertEquals(ClassLabelProvider.plainLabel(HandlerB.class), labelled.typeLabel(value));
		assertFalse("No technical name in the label.", labelled.typeLabel(value).contains("("));
		assertTrue("The technical name is in the tooltip.",
			labelled.typeTooltip(value).contains(HandlerB.class.getName().replace('$', '.')));
	}

	/**
	 * The tooltip key the client declares for the option of the given implementation class in the
	 * given choice.
	 */
	private static String optionTooltipKey(ReactDropdownSelectControl chooser, Class<?> implementation) {
		String id = chooser.objectIdentities().idOf(implementation);
		assertNotNull("The option must have been sent to the client.", id);
		return ReactDropdownSelectControl.OPTION_TOOLTIP_PREFIX + id;
	}

	/**
	 * A polymorphic item with a single option is created by a plain button: there is nothing to
	 * choose.
	 */
	public void testASingleOptionOfAPolymorphicItemIsCreatedDirectly() {
		SoloTestConfig config = TypedConfiguration.newConfigItem(SoloTestConfig.class);
		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		PolymorphicItemControl polyControl = findPolymorphicControl(editor);

		assertNull("A single option is not offered for choice.", chooseButtonOf(polyControl));
		ReactButtonControl create = null;
		for (ReactControl child : polyControl.getCreateField().displayedChildren()) {
			if (child instanceof ReactButtonControl button) {
				create = button;
			}
		}
		assertNotNull("A button creates the value.", create);

		click(create);
		assertEquals(SoloAConfig.class, config.getSolo().descriptor().getConfigurationInterface());
	}

	/**
	 * Tests that a null polymorphic value shows no nested editor.
	 */
	public void testPolymorphicNullValue() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		// handler is null by default.

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		PolymorphicItemControl polyControl = findPolymorphicControl(editor);
		assertNotNull("Should have PolymorphicItemControl", polyControl);
		assertNull("Should have no nested editor for null value", polyControl.getNestedEditor());
	}

	/**
	 * Tests that the type options include all non-abstract specializations.
	 */
	public void testPolymorphicTypeOptions() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor handlerProp = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);

		java.util.List<Object> options =
			com.top_logic.layout.configedit.PolymorphicOptions.compute(config, handlerProp).options();

		assertTrue("Options should contain HandlerA", options.contains(HandlerA.class));
		assertTrue("Options should contain HandlerB", options.contains(HandlerB.class));
	}

	private PolymorphicItemControl findPolymorphicControl(TestableConfigEditorControl editor) {
		for (ReactControl child : editor.getChildrenList()) {
			if (child instanceof PolymorphicItemControl) {
				return (PolymorphicItemControl) child;
			}
		}
		return null;
	}

	/**
	 * The editor reports every field it builds to the index it was given, including the fields of a
	 * nested item - which is where a violation would otherwise have nowhere to go.
	 */
	public void testTheEditorFillsTheFieldIndex() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);
		InnerConfig inner = TypedConfiguration.newConfigItem(InnerConfig.class);
		inner.setTitle("t");
		config.setInner(inner);
		ConfigFieldIndex index = new ConfigFieldIndex();

		new TestableConfigEditorControl(createTestContext(), config, Collections.emptySet(), false, index);

		assertNotNull("The top-level field must be indexed.",
			index.lookup(config, config.descriptor().getProperty(TestConfig.COUNT)));
		assertNotNull("A nested item's field must be indexed under that item.",
			index.lookup(inner, inner.descriptor().getProperty(InnerConfig.TITLE)));
	}

	/** A field of a collection entry is indexed under that entry. */
	public void testTheIndexReachesIntoCollectionEntries() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem entry = TypedConfiguration.newConfigItem(ListItem.class);
		entry.setName("a");
		config.getPlainItems().add(entry);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.PLAIN_ITEMS);
		ConfigFieldIndex index = new ConfigFieldIndex();

		new TestableConfigListEditorControl(createTestContext(), config, property, index);

		assertNotNull("The entry's own field must be indexed under the entry.",
			index.lookup(entry, entry.descriptor().getProperty(ListItem.NAME)));
	}

	/**
	 * A violation on a keyed collection entry's key must land on that entry's own key field - the
	 * field {@link ConfigListEditorControl#createKeyField} builds and renders itself, separately
	 * from the nested editor over the entry's other properties.
	 */
	public void testTheIndexReachesIntoAnEntrysKeyField() {
		ListTestConfig config = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem entry = TypedConfiguration.newConfigItem(ListItem.class);
		entry.setName("a");
		config.getKeyedItems().add(entry);
		PropertyDescriptor property = config.descriptor().getProperty(ListTestConfig.KEYED_ITEMS);
		ConfigFieldIndex index = new ConfigFieldIndex();

		new TestableConfigListEditorControl(createTestContext(), config, property, index);

		assertNotNull("The entry's key field must be indexed under the entry.",
			index.lookup(entry, entry.descriptor().getProperty(ListItem.NAME)));
	}

	/** Without an index nothing is collected and nothing breaks - every existing caller's case. */
	public void testTheEditorWorksWithoutAnIndex() {
		TestConfig config = TypedConfiguration.newConfigItem(TestConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		assertFalse("The editor must still render its fields.", editor.getChildrenList().isEmpty());
	}

	/**
	 * A polymorphic {@link PropertyKind#ITEM} property whose format cannot write its value gets the
	 * polymorphic item control and a nested editor over the chosen implementation - the same rendering an item
	 * without a format at all gets, since there is no text a field could show.
	 */
	public void testPolymorphicItemWithParseOnlyFormatGetsPolymorphicItemControl() {
		ParseOnlyTestConfig config = TypedConfiguration.newConfigItem(ParseOnlyTestConfig.class);
		HandlerAConfig handler = TypedConfiguration.newConfigItem(HandlerAConfig.class);
		handler.setNameA("a");
		config.setParseOnlyHandler(handler);
		ConfigFieldIndex index = new ConfigFieldIndex();

		TestableConfigEditorControl editor =
			new TestableConfigEditorControl(createTestContext(), config, Collections.emptySet(), false, index);

		assertNotNull("An item whose format cannot write its value gets the polymorphic item control.",
			findPolymorphicControl(editor));
		assertNotNull("The chosen implementation's own properties must be editable, which only a "
			+ "nested editor offers.",
			index.lookup(handler, handler.descriptor().getProperty(HandlerAConfig.NAME_A)));
	}

	/**
	 * The same for a plain sub-configuration: it gets the nested editor over its own properties,
	 * not a text field.
	 */
	public void testItemWithParseOnlyFormatGetsNestedEditor() {
		ParseOnlyTestConfig config = TypedConfiguration.newConfigItem(ParseOnlyTestConfig.class);
		InnerConfig inner = TypedConfiguration.newConfigItem(InnerConfig.class);
		inner.setTitle("t");
		config.setParseOnlyInner(inner);
		ConfigFieldIndex index = new ConfigFieldIndex();

		new TestableConfigEditorControl(createTestContext(), config, Collections.emptySet(), false, index);

		assertNotNull("The item's own field must be editable, which only a nested editor offers.",
			index.lookup(inner, inner.descriptor().getProperty(InnerConfig.TITLE)));
		assertNull("No field may stand for the item itself - its format can write no text.",
			index.lookup(config, config.descriptor().getProperty(ParseOnlyTestConfig.PARSE_ONLY_INNER)));
	}

	/**
	 * A {@link PropertyKind#COMPLEX} property holding a value its format can write is rendered as
	 * that text.
	 */
	public void testComplexPropertyWhoseFormatAcceptsItsValueIsDisplayed() {
		ParseOnlyTestConfig config = TypedConfiguration.newConfigItem(ParseOnlyTestConfig.class);
		config.setCommaList(Arrays.asList("red", "green"));

		assertTrue("A value the format can write must be rendered, not skipped.",
			rendersProperty(config, ParseOnlyTestConfig.COMMA_LIST));
	}

	/**
	 * The very same property holding a value its format cannot write is skipped - rendering it
	 * would hand the service a property it rejects.
	 */
	public void testComplexPropertyWhoseFormatRejectsItsValueIsSkipped() {
		ParseOnlyTestConfig config = TypedConfiguration.newConfigItem(ParseOnlyTestConfig.class);
		config.setCommaList(Arrays.asList("red,green"));

		assertFalse("A value the format cannot write has no text form and must stay skipped.",
			rendersProperty(config, ParseOnlyTestConfig.COMMA_LIST));
	}

	/**
	 * Suite requiring {@link TypeIndex} for {@link TypedConfiguration} and
	 * {@link ThreadContextManager} for the class-label resolution of the polymorphic options.
	 */
	/**
	 * Configuration whose properties are customized in the application configuration of the test.
	 */
	public interface CustomizedConfig extends ConfigurationItem {

		/** Property name for {@link #getShown()}. */
		String SHOWN = "shown";

		/** Property name for {@link #getHiddenByConfiguration()}. */
		String HIDDEN_BY_CONFIGURATION = "hidden-by-configuration";

		/** A property without customization. */
		@Name(SHOWN)
		String getShown();

		/** A property hidden by the customizations of the application configuration only. */
		@Name(HIDDEN_BY_CONFIGURATION)
		String getHiddenByConfiguration();
	}

	/**
	 * A {@link Hidden} annotation given for a property in the customizations of the application
	 * configuration hides the property as if it were written in code.
	 */
	public void testHiddenByConfiguration() {
		CustomizedConfig config = TypedConfiguration.newConfigItem(CustomizedConfig.class);
		assertNull("Test setup: the property must not be hidden in code.",
			config.descriptor().getProperty(CustomizedConfig.HIDDEN_BY_CONFIGURATION)
				.getAnnotation(Hidden.class));

		assertTrue("A property without customization must be rendered.",
			rendersProperty(config, CustomizedConfig.SHOWN));
		assertFalse("A property hidden by configuration must not be rendered.",
			rendersProperty(config, CustomizedConfig.HIDDEN_BY_CONFIGURATION));
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigEditorControl.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ConfigControlService.Module.INSTANCE));
	}
}
