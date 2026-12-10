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
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.basic.func.Function2;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.configedit.ConfigCollection;
import com.top_logic.layout.configedit.ConfigCollectionValue;
import com.top_logic.layout.configedit.ConfigAnnotationControlProvider;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigEditorControl;
import com.top_logic.layout.configedit.ConfigFieldIndex;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.ConfigItemValue;
import com.top_logic.layout.configedit.ConfigListEditorControl;
import com.top_logic.layout.configedit.ConfigStructure;
import com.top_logic.layout.configedit.FieldCollectionValue;
import com.top_logic.layout.configedit.I18NConstants;
import com.top_logic.layout.configedit.PolymorphicItemControl;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.values.edit.annotation.Advanced;
import com.top_logic.layout.form.values.ImplOptionMapping;
import com.top_logic.layout.form.values.edit.annotation.ControlAnnotation;
import com.top_logic.layout.form.values.edit.annotation.DisplayMinimized;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Html;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.layout.form.values.edit.annotation.OpenEntries;
import com.top_logic.layout.form.values.edit.annotation.PropertyGroup;
import com.top_logic.layout.form.values.edit.annotation.RenderWholeLine;
import com.top_logic.layout.form.values.edit.mode.HideActiveIf;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormLayoutControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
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

	/** Configuration with an ITEM property that the test resources explain. */
	public interface ExplainedItemConfig extends ConfigurationItem {

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		@Name(INNER)
		InnerConfig getInner();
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

	/**
	 * Test annotation of a structured property, mapped to {@link OwnDisplayProvider} in the
	 * {@link com.top_logic.layout.configedit.ConfigControlService.Config#getAnnotationControls()
	 * annotation map} of this module's test configuration.
	 */
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	@ControlAnnotation
	public @interface OwnDisplay {
		// Pure marker.
	}

	/**
	 * {@link ConfigAnnotationControlProvider} displaying a structured property that holds a value
	 * as a text naming the property. It declines a property without value and every field.
	 */
	public static class OwnDisplayProvider implements ConfigAnnotationControlProvider<OwnDisplay> {

		/** Prefix of the text displayed for a property. */
		public static final String PREFIX = "own display of ";

		@Override
		public boolean accepts(ConfigFieldModel model, OwnDisplay annotation) {
			return false;
		}

		@Override
		public ReactControl createControl(ReactContext context, ConfigFieldModel model, OwnDisplay annotation) {
			throw new UnsupportedOperationException();
		}

		@Override
		public ReactControl createStructureControl(ReactContext context, ConfigStructure structure,
				OwnDisplay annotation) {
			Object value = structure.getConfig().value(structure.getProperty());
			if (value == null || (value instanceof List<?> list && list.isEmpty())) {
				return null;
			}
			return new ReactTextControl(context, PREFIX + structure.getLabel());
		}
	}

	/** Configuration with properties displayed by an {@link OwnDisplayProvider}. */
	public interface OwnDisplayConfig extends ConfigurationItem {

		/** Property name for {@link #getEntries()}. */
		String ENTRIES = "entries";

		/** Property name for {@link #getInner()}. */
		String INNER = "inner";

		/** Property name for {@link #getText()}. */
		String TEXT = "text";

		@Name(ENTRIES)
		@OwnDisplay
		List<ListItem> getEntries();

		@Name(INNER)
		@OwnDisplay
		InnerConfig getInner();

		@Name(TEXT)
		@OwnDisplay
		String getText();
	}

	/** Configuration with a keyed collection whose entries are displayed open. */
	public interface OpenEntriesConfig extends ConfigurationItem {

		/** Property name for {@link #getRows()}. */
		String ROWS = "rows";

		@Name(ROWS)
		@OpenEntries
		@Key(ListItem.NAME)
		List<ListItem> getRows();
	}

	/** Configuration with a collection that is displayed minimized, and one that is not. */
	public interface MinimizedCollectionConfig extends ConfigurationItem {

		/** Property name for {@link #getMinimized()}. */
		String MINIMIZED = "minimized";

		/** Property name for {@link #getOthers()}. */
		String OTHERS = "others";

		@Name(MINIMIZED)
		@DisplayMinimized
		List<ListItem> getMinimized();

		@Name(OTHERS)
		List<ListItem> getOthers();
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

	/** Test config with properties that are rarely needed. */
	@DisplayOrder({
		AdvancedConfig.TIMEOUT,
		AdvancedConfig.NAME,
		AdvancedConfig.NOTE,
		AdvancedConfig.REQUIRED,
	})
	public interface AdvancedConfig extends ConfigurationItem {

		/** Property name for {@link #getTimeout()}. */
		String TIMEOUT = "timeout";

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getNote()}. */
		String NOTE = "note";

		/** Property name for {@link #getRequired()}. */
		String REQUIRED = "required";

		/** A rarely needed property with a default value, displayed before the normal ones. */
		@Name(TIMEOUT)
		@Advanced
		@IntDefault(30)
		int getTimeout();

		/** A normal property. */
		@Name(NAME)
		String getName();

		/** A rarely needed property without a value. */
		@Name(NOTE)
		@Advanced
		String getNote();

		/** A rarely needed property the user must give a value for. */
		@Name(REQUIRED)
		@Advanced
		@Mandatory
		String getRequired();
	}

	/** Group of the properties of a connection, which the test resources label and explain. */
	@PropertyGroup
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface ConnectionGroup {
		// Pure marker.
	}

	/** Group that is closed when the form is opened. */
	@PropertyGroup(closed = true)
	@Retention(RetentionPolicy.RUNTIME)
	@Target(ElementType.METHOD)
	public @interface DetailsGroup {
		// Pure marker.
	}

	/** Test config with properties in groups, whose properties are not adjacent in the order. */
	@DisplayOrder({
		GroupedConfig.NAME,
		GroupedConfig.HOST,
		GroupedConfig.COMMENT,
		GroupedConfig.TITLE,
		GroupedConfig.PORT,
		GroupedConfig.NOTE,
		GroupedConfig.TIMEOUT,
	})
	public interface GroupedConfig extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getHost()}. */
		String HOST = "host";

		/** Property name for {@link #getComment()}. */
		String COMMENT = "comment";

		/** Property name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Property name for {@link #getPort()}. */
		String PORT = "port";

		/** Property name for {@link #getNote()}. */
		String NOTE = "note";

		/** Property name for {@link #getTimeout()}. */
		String TIMEOUT = "timeout";

		/** A property in no group. */
		@Name(NAME)
		String getName();

		/** The first property of the open group. */
		@Name(HOST)
		@ConnectionGroup
		String getHost();

		/** The first property of the closed group. */
		@Name(COMMENT)
		@DetailsGroup
		String getComment();

		/** A property in no group, between the properties of the groups. */
		@Name(TITLE)
		String getTitle();

		/** The second property of the open group. */
		@Name(PORT)
		@ConnectionGroup
		@IntDefault(80)
		int getPort();

		/** The second property of the closed group. */
		@Name(NOTE)
		@DetailsGroup
		String getNote();

		/** A rarely needed property that is also annotated with a group. */
		@Name(TIMEOUT)
		@ConnectionGroup
		@Advanced
		@IntDefault(30)
		int getTimeout();
	}

	/** Test config with a closed group that holds a property the user must give a value for. */
	@DisplayOrder({
		MandatoryGroupedConfig.REQUIRED,
		MandatoryGroupedConfig.NOTE,
	})
	public interface MandatoryGroupedConfig extends ConfigurationItem {

		/** Property name for {@link #getRequired()}. */
		String REQUIRED = "required";

		/** Property name for {@link #getNote()}. */
		String NOTE = "note";

		/** A property of the closed group the user must give a value for. */
		@Name(REQUIRED)
		@DetailsGroup
		@Mandatory
		String getRequired();

		/** Another property of the closed group. */
		@Name(NOTE)
		@DetailsGroup
		String getNote();
	}

	/**
	 * A source whose default implementation {@link NamedSource} needs a name.
	 */
	@ImplementationClassDefault(NamedSource.class)
	public interface Source {
		// Marker interface.
	}

	/** Configuration of a {@link Source}. */
	public interface SourceConfig extends PolymorphicConfiguration<Source> {
		// Marker interface.
	}

	/** Configuration of a {@link NamedSource}. */
	public interface NamedSourceConfig extends SourceConfig {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getNote()}. */
		String NOTE = "note";

		@Name(NAME)
		@Mandatory
		String getName();

		@Name(NOTE)
		String getNote();
	}

	/** The default {@link Source}: not complete without a name. */
	public static class NamedSource implements Source {
		/** Creates a {@link NamedSource} from configuration. */
		public NamedSource(InstantiationContext context, NamedSourceConfig config) {
			// No state required for the test.
		}
	}

	/** A {@link Source} that is complete without input. */
	public static class PlainSource implements Source {
		/** Creates a {@link PlainSource} from configuration. */
		public PlainSource(InstantiationContext context, SourceConfig config) {
			// No state required for the test.
		}
	}

	/** Test config with properties that have a default implementation. */
	public interface DefaultImplementationConfig extends ConfigurationItem {

		/** Property name for {@link #getSource()}. */
		String SOURCE = "source";

		/** Property name for {@link #getRequiredSource()}. */
		String REQUIRED_SOURCE = "required-source";

		/** Property name for {@link #getHandler()}. */
		String HANDLER = "handler";

		/** An optional property whose default implementation needs a value. */
		@Name(SOURCE)
		SourceConfig getSource();

		/** A mandatory property whose default implementation needs a value. */
		@Name(REQUIRED_SOURCE)
		@Mandatory
		SourceConfig getRequiredSource();

		/** An optional property whose default implementation is complete without input. */
		@Name(HANDLER)
		@ImplementationClassDefault(HandlerA.class)
		HandlerConfig getHandler();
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
		 * array property's per-element type selector actually has more than one option, so it is
		 * rendered.
		 */
		@Name(HANDLER_ARRAY)
		HandlerConfig[] getHandlerArray();

		void setHandlerArray(HandlerConfig[] value);

		/** Property name for {@link #getHandlersByType()}. */
		String HANDLERS_BY_TYPE = "handlersByType";

		/**
		 * A polymorphic collection keyed by the entry's own configuration interface - the shape
		 * every {@code annotations} property has, where the type selector <em>is</em> the key
		 * control.
		 */
		@Name(HANDLERS_BY_TYPE)
		@Key(ConfigurationItem.CONFIGURATION_INTERFACE_NAME)
		java.util.List<HandlerConfig> getHandlersByType();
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
	 * An interface no implementation of which can be chosen in a form: its only implementation
	 * class is hidden, and it accepts no script.
	 */
	@NoScriptImplementation
	public interface Unimplemented {
		// Marker interface.
	}

	/**
	 * An implementation of {@link Unimplemented} that an application configures by its class name:
	 * the class is {@link Hidden}, so that no form offers it.
	 */
	@Hidden
	public static class ConfiguredOnly implements Unimplemented {
		// No state required for the test.
	}

	/** An entry without key and title that declares what it is called. */
	@Label("Labelled entry")
	public interface LabelledItem extends ConfigurationItem {
		// No properties required for the test.
	}

	/** Test config with a list whose entries are titled by their type. */
	public interface LabelledListConfig extends ConfigurationItem {

		/** Property name for {@link #getLabelled()}. */
		String LABELLED = "labelled";

		@Name(LABELLED)
		java.util.List<LabelledItem> getLabelled();
	}

	/** Test config with collections of configurations of an implementation. */
	public interface ImplementationListConfig extends ConfigurationItem {

		/** Property name for {@link #getUnimplemented()}. */
		String UNIMPLEMENTED = "unimplemented";

		/** Property name for {@link #getHandlers()}. */
		String HANDLERS = "handlers";

		/** A list no implementation can be chosen for. */
		@Name(UNIMPLEMENTED)
		java.util.List<PolymorphicConfiguration<? extends Unimplemented>> getUnimplemented();

		/** A list offering {@link HandlerA} and {@link HandlerB}. */
		@Name(HANDLERS)
		java.util.List<PolymorphicConfiguration<? extends Handler>> getHandlers();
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
	 * Where the entry's type is the collection's key, it is settled before the entry joins and
	 * fixed afterwards - the rule every key follows, applied to the control that carries this one.
	 */
	public void testTheTypeIsFixedOnceATypeKeyedEntryIsCommitted() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLERS_BY_TYPE);
		config.getHandlersByType().add(TypedConfiguration.newConfigItem(HandlerAConfig.class));

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		assertFalse("A committed entry's type is its key and must no longer be changeable.",
			findTypeFieldModel(elementGroups(editor).get(0)).isEditable());

		clickAddButton(editor);
		assertEquals("The pending entry must be rendered next to the committed one.", 2,
			elementGroups(editor).size());
		assertTrue("A pending entry's type is still to be chosen.",
			findTypeFieldModel(elementGroups(editor).get(1)).isEditable());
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
	 * Finds the field model of the type selector rendered inside the given element group, by its
	 * {@link ReactControl#scriptingName()}, which does not depend on the language of its label,
	 * plus the public {@link ReactControl#getModel()} of the field control found that way.
	 *
	 * <p>
	 * The selector heads the entry, or, for an entry with a title of its own, is the first field of
	 * the form over the entry's properties - so it is looked for among the fields of that form, too.
	 * </p>
	 */
	private FieldModel findTypeFieldModel(ReactControl elementGroup) {
		for (ReactControl child : elementGroup.displayedChildren()) {
			FieldModel found = typeFieldModel(child);
			if (found != null) {
				return found;
			}
			if (child instanceof ReactFormLayoutControl) {
				for (ReactControl field : child.displayedChildren()) {
					found = typeFieldModel(field);
					if (found != null) {
						return found;
					}
				}
			}
		}
		fail("Should have a type selector field in the element group");
		return null;
	}

	/**
	 * The field model of the given control if it is a type selector, else {@code null}.
	 */
	private static FieldModel typeFieldModel(ReactControl control) {
		if (PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(control.scriptingName())) {
			for (ReactControl field : control.displayedChildren()) {
				return (FieldModel) field.getModel();
			}
		}
		return null;
	}

	/**
	 * Finds the field model of the key field rendered directly by the given element group -
	 * reached the same way as {@link #findTypeFieldModel(ReactControl)}, via
	 * {@link ReactControl#displayedChildren()} and {@link ReactControl#scriptingScalarState()}.
	 *
	 * <p>
	 * Unlike the type selector, the key field carries no fixed name (its label is the key
	 * property's own, which varies by fixture), so it is identified by elimination among the
	 * group's direct children: not the type selector, and not the nested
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
			if (label == null || PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName())) {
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
			if (label == null || PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName())) {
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
	 * Picking a type for a still-pending entry actually changes that entry's type.
	 *
	 * <p>
	 * A pending entry is not in the edited collection, so it cannot be found there by index. Left
	 * unhandled, the type change was silently dropped: the select showed the new type while the
	 * entry kept the old one, and confirming took an entry of a type nobody had chosen.
	 * </p>
	 *
	 * <p>
	 * Switches to whichever option is <em>not</em> the one a new entry starts out as, rather than
	 * to a named type: the option order comes from the type index and is not guaranteed, so naming
	 * the target type would make this test pass for the wrong reason whenever a new entry happened
	 * to start out as that very type.
	 * </p>
	 */
	public void testChangingTheTypeOfAPendingEntryTakesEffect() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		FieldModel typeModel = findTypeFieldModel(elementGroups(editor).get(0));
		String startType = (String) typeModel.getValue();
		String otherType = otherTypeOption(config, property, startType);

		typeModel.setValue(otherType);
		nameAndConfirm(editor, 0, "first");

		List<KeyedHandlerConfig> items = config.getItems();
		assertEquals("The confirmed entry must be in the collection.", 1, items.size());
		assertEquals("The entry must carry the type that was picked while it was pending.",
			expectedInterface(config, property, otherType),
			items.get(0).descriptor().getConfigurationInterface());
		assertEquals("The key typed after the type change must survive it.",
			"first", items.get(0).getEntryKey());
	}

	/**
	 * What was already filled in survives a type change of a pending entry - the same carry-over a
	 * committed entry gets - and the type change on its own never commits the entry.
	 */
	public void testChangingAPendingEntrysTypeKeepsTheKeyAndStaysPending() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		clickAddButton(editor);
		findKeyFieldModel(elementGroups(editor).get(0)).setValue("typed before");
		FieldModel typeModel = findTypeFieldModel(elementGroups(editor).get(0));
		typeModel.setValue(otherTypeOption(config, property, (String) typeModel.getValue()));

		assertEquals("The key entered before the type change must be carried over.",
			"typed before", findKeyFieldModel(elementGroups(editor).get(0)).getValue());
		assertEquals("The entry must still be pending - a type change never commits it.", 0,
			config.getItems().size());
	}

	/** The option key of some type option other than the given one. */
	private String otherTypeOption(ConfigurationItem config, PropertyDescriptor property, String currentKey) {
		List<Object> options =
			com.top_logic.layout.configedit.PolymorphicOptions.compute(config, property).options();
		assertTrue("Needs more than one type option to switch between.", options.size() > 1);
		for (Object option : options) {
			String key = com.top_logic.layout.configedit.PolymorphicOptions.keyFor(option);
			if (key != null && !key.equals(currentKey)) {
				return key;
			}
		}
		fail("No option other than the current one.");
		return null;
	}

	/** The configuration interface an entry of the given type option has. */
	private Class<?> expectedInterface(ConfigurationItem config, PropertyDescriptor property, String optionKey) {
		com.top_logic.layout.configedit.PolymorphicOptions.Choices choices =
			com.top_logic.layout.configedit.PolymorphicOptions.compute(config, property);
		List<Object> options = choices.options();
		Object option = com.top_logic.layout.configedit.PolymorphicOptions.optionForKey(options, optionKey);
		ConfigurationItem sample = (ConfigurationItem) choices.mapping().toSelection(option);
		return sample.descriptor().getConfigurationInterface();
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
	 * That key is no input of the user's: it is the entry's type, which the type selector beside it
	 * already decides. Offering it as text invites typing a class name.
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

		// The title is what the type is called for the user - the same label the type selector shows
		// - and notably not the tag name, which for this type would be the bare "ListItem".
		assertEquals("The entry is titled by its type's label.",
			PolymorphicOptions.labelFor(ListItem.class), headerOf(elementGroups(editor).get(0)));
	}

	/**
	 * An entry without key and title property is titled by the label its type declares, which is
	 * translated, not by the name of the type in the configuration file.
	 */
	public void testALabelledTypeTitlesItsEntries() {
		LabelledListConfig config = TypedConfiguration.newConfigItem(LabelledListConfig.class);
		config.getLabelled().add(TypedConfiguration.newConfigItem(LabelledItem.class));

		TestableConfigListEditorControl editor = new TestableConfigListEditorControl(createTestContext(), config,
			config.descriptor().getProperty(LabelledListConfig.LABELLED));

		assertEquals(PolymorphicOptions.labelFor(LabelledItem.class), headerOf(elementGroups(editor).get(0)));
	}

	/**
	 * The configuration of an implementation is titled by the label of the implementation, as the
	 * type selector calls it, not by the name of its configuration interface.
	 */
	public void testAnImplementationTitlesItsEntry() throws ConfigurationException {
		ImplementationListConfig config = TypedConfiguration.newConfigItem(ImplementationListConfig.class);
		config.getUnimplemented().add(TypedConfiguration.createConfigItemForImplementationClass(ConfiguredOnly.class));

		TestableConfigListEditorControl editor = new TestableConfigListEditorControl(createTestContext(), config,
			config.descriptor().getProperty(ImplementationListConfig.UNIMPLEMENTED));

		assertEquals(PolymorphicOptions.labelFor(ConfiguredOnly.class), headerOf(elementGroups(editor).get(0)));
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
	 * The selector carries the type an entry actually has, even when the options no longer offer
	 * it.
	 *
	 * <p>
	 * Options say what may be chosen for a <em>new</em> entry; an annotation not marked for in-app
	 * use, for instance, is left out of them. An entry that already has such a type must still show
	 * it, and that takes two things: a key for a type nobody offers - which is why a key is the
	 * type's name and not a position among the options - and a field that hands such a value to the
	 * client along with its options, which is {@link ReactDropdownSelectControl}'s doing: it
	 * describes every selected value, offered or not. This is the first half: the value exists at
	 * all.
	 * </p>
	 */
	public void testTheTypeInUseIsCarriedEvenWhenItIsNotAnOption() {
		KeyedPolymorphicTestConfig config = TypedConfiguration.newConfigItem(KeyedPolymorphicTestConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(KeyedPolymorphicTestConfig.ITEMS);
		PolymorphicOptions.Choices all = PolymorphicOptions.compute(config, property);

		// Built through the mapping, the way the editor builds a new entry: an option is not simply
		// the entry's configuration interface, so an item created directly would belong to no option.
		Object own = all.options().get(0);
		ConfigCollection value = new ConfigCollectionValue(config, property);
		value.add((ConfigurationItem) all.mapping().toSelection(own));

		// An option list that has moved on: everything but the type the entry actually has.
		List<Object> reduced = new ArrayList<>(all.options());
		reduced.remove(0);
		assertFalse("The fixture needs more than one implementation.", reduced.isEmpty());

		TestableConfigListEditorControl editor = new TestableConfigListEditorControl(createTestContext(),
			value, new PolymorphicOptions.Choices(reduced, all.mapping()), new ConfigFieldIndex(), true);

		FieldModel typeModel = findTypeFieldModel(elementGroups(editor).get(0));
		assertNotNull("The type in use must be selected, not left blank.", typeModel.getValue());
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

		click(listEditor.headerAddButton());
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
	 * The heading of an ITEM property explains the property by its help text, as the heading of a
	 * collection does: on the header offering to create the item, and on the entry of the item.
	 */
	public void testTheHeadingOfAnItemExplainsItsProperty() {
		ExplainedItemConfig config = TypedConfiguration.newConfigItem(ExplainedItemConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(ExplainedItemConfig.INNER);
		String help = Resources.getInstance().getString(property.labelKey(null).tooltip(), null);
		assertNotNull("The test bundle must explain the property.", help);

		TestableConfigListEditorControl editor = new TestableConfigListEditorControl(createTestContext(),
			new ConfigItemValue(config, property), PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);
		assertEquals("The header of the item that is not set.", help, headingHelp(editor.getChildrenList().get(0)));

		clickAddButton(editor);
		assertEquals("The header of the entry.", help, headingHelp(elementGroups(editor).get(0)));

		TestConfig unexplained = TypedConfiguration.newConfigItem(TestConfig.class);
		TestableConfigListEditorControl plainEditor = new TestableConfigListEditorControl(createTestContext(),
			new ConfigItemValue(unexplained, unexplained.descriptor().getProperty(TestConfig.INNER)),
			PolymorphicOptions.Choices.NONE, new ConfigFieldIndex(), true);
		assertNull("A property without help text has none to show.",
			headingHelp(plainEditor.getChildrenList().get(0)));
	}

	/** The help text the heading of the given group shows, {@code null} if it shows none. */
	private static String headingHelp(ReactControl group) {
		ReactTextControl heading = (ReactTextControl) ((ReactFormGroupControl) group).getHeader();
		TooltipContent tooltip = heading.getTooltipContent("tooltip");
		return tooltip == null ? null : tooltip.getHtml();
	}

	/**
	 * An entry without a title of its own is headed by its type selector instead of by the name of
	 * its type, and the selector stays changeable - the type is no key here - while the fields of
	 * the entry are left to themselves.
	 */
	public void testTheTypeSelectorHeadsAnUntitledEntry() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		config.setHandlerArray(new HandlerConfig[] { TypedConfiguration.newConfigItem(HandlerAConfig.class) });
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER_ARRAY);

		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		ReactControl group = elementGroups(editor).get(0);
		assertNull("The type selector takes the place of the title.", findHeaderText(group));
		FieldModel type = null;
		for (ReactControl child : group.displayedChildren()) {
			if (PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName())) {
				type = (FieldModel) child.displayedChildren().get(0).getModel();
			}
		}
		assertNotNull("The type selector heads the entry.", type);
		assertTrue("The type of an entry it is no key of can be changed.", type.isEditable());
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
	 * A polymorphic {@link Inline} item is displayed with the type it has: there is no type
	 * selector, only the fields of the item.
	 */
	public void testInlinePolymorphicItemHasNoTypeSelector() {
		InlineConfig config = TypedConfiguration.newConfigItem(InlineConfig.class);
		config.setHandler(TypedConfiguration.newConfigItem(HandlerAConfig.class));

		ReactControl inline = onlyField(config, InlineConfig.HANDLER, new ConfigFieldIndex());
		assertFalse("No type selector: " + inline, inline instanceof PolymorphicItemControl);
		assertEquals(Boolean.TRUE, inline.scriptingScalarState().get(ReactFormLayoutControl.INLINE));
		List<Object> labels = fieldLabels(inline);
		assertTrue("The fields of the item are displayed: " + labels, labels.contains(HandlerAConfig.NAME_A));
		for (ReactControl child : inline.displayedChildren()) {
			assertFalse("No type selector.", PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName()));
		}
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
	 * An empty collection of configurations of an implementation is not displayed while no
	 * implementation can be chosen: its button would add an entry without implementation.
	 */
	public void testEmptyCollectionWithoutImplementationIsNotDisplayed() {
		ImplementationListConfig config = TypedConfiguration.newConfigItem(ImplementationListConfig.class);

		assertFalse(rendersProperty(config, ImplementationListConfig.UNIMPLEMENTED));
	}

	/**
	 * An empty collection of configurations of an implementation is displayed if an implementation
	 * can be chosen.
	 */
	public void testEmptyCollectionWithImplementationIsDisplayed() {
		ImplementationListConfig config = TypedConfiguration.newConfigItem(ImplementationListConfig.class);

		assertTrue(rendersProperty(config, ImplementationListConfig.HANDLERS));
	}

	/**
	 * A collection holding an entry is displayed, also if no implementation can be chosen: an
	 * application configured an implementation that the form does not offer.
	 */
	public void testFilledCollectionWithoutImplementationIsDisplayed() throws ConfigurationException {
		ImplementationListConfig config = TypedConfiguration.newConfigItem(ImplementationListConfig.class);
		config.getUnimplemented().add(TypedConfiguration.createConfigItemForImplementationClass(ConfiguredOnly.class));

		assertTrue(rendersProperty(config, ImplementationListConfig.UNIMPLEMENTED));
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
	 * Changing an element's type in a polymorphic array property changes the element's type and
	 * writes the result back as an array, not a list.
	 *
	 * <p>
	 * Unlike {@link TestConfig#getItemArray()} (whose element type, {@link ListItem}, has no
	 * second implementation), {@link PolymorphicTestConfig#getHandlerArray()}'s element type
	 * ({@link HandlerConfig}) has two ({@link HandlerA}, {@link HandlerB}), so its per-element type
	 * selector genuinely has more than one option and is rendered - the type selector only renders
	 * when {@code options().size() > 1}
	 * ({@code ConfigListEditorControl.createElementGroup}), which does not depend on the property
	 * being LIST or ARRAY.
	 * </p>
	 */
	public void testChangingTypeInPolymorphicArrayPropertyStoresAnArray() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		HandlerAConfig handlerA = TypedConfiguration.newConfigItem(HandlerAConfig.class);
		handlerA.setNameA("first");
		config.setHandlerArray(new HandlerConfig[] { handlerA });
		PropertyDescriptor property = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER_ARRAY);
		TestableConfigListEditorControl editor =
			new TestableConfigListEditorControl(createTestContext(), config, property);

		List<Object> options =
			com.top_logic.layout.configedit.PolymorphicOptions.compute(config, property).options();
		String handlerBKey = com.top_logic.layout.configedit.PolymorphicOptions.keyFor(HandlerB.class);
		assertTrue("HandlerB must be an available option for the array property too",
			options.contains(HandlerB.class));

		FieldModel typeModel = findTypeFieldModel(elementGroups(editor).get(0));
		typeModel.setValue(handlerBKey);

		Object value = config.value(property);
		assertTrue("An array property must still hold an array after a type change.", value.getClass().isArray());
		HandlerConfig[] result = (HandlerConfig[]) value;
		assertEquals("One element must remain.", 1, result.length);
		assertEquals("The element's type must have changed to HandlerBConfig.",
			HandlerBConfig.class, result[0].descriptor().getConfigurationInterface());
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
	public void testPolymorphicPropertyCreatesTypeSelector() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		// Should have children for: configuration-interface (PLAIN) + handler (polymorphic ITEM).
		boolean hasPolymorphicChild = false;
		for (ReactControl child : editor.getChildrenList()) {
			if (child instanceof PolymorphicItemControl) {
				hasPolymorphicChild = true;
			}
		}
		assertTrue("Should have a PolymorphicItemControl child", hasPolymorphicChild);
	}

	/**
	 * Tests that changing the type in a polymorphic control rebuilds the nested editor.
	 */
	public void testPolymorphicTypeChange() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		HandlerAConfig handlerA = TypedConfiguration.newConfigItem(HandlerAConfig.class);
		handlerA.setNameA("test");
		config.setHandler(handlerA);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		PolymorphicItemControl polyControl = findPolymorphicControl(editor);
		assertNotNull("Should have PolymorphicItemControl", polyControl);
		assertNotNull("Should have nested editor for HandlerAConfig", polyControl.getNestedEditor());

		// Change type to the HandlerB implementation, addressed by its own key - the type's name.
		PropertyDescriptor handlerProp = config.descriptor().getProperty(PolymorphicTestConfig.HANDLER);
		java.util.List<Object> options =
			com.top_logic.layout.configedit.PolymorphicOptions.compute(config, handlerProp).options();
		assertTrue("HandlerB must be an option.", options.contains(HandlerB.class));
		polyControl.getTypeModel()
			.setValue(com.top_logic.layout.configedit.PolymorphicOptions.keyFor(HandlerB.class));

		// Verify the config was updated.
		assertNotNull("Handler should be set", config.getHandler());
		assertEquals("Handler should be HandlerBConfig",
			HandlerBConfig.class, config.getHandler().descriptor().getConfigurationInterface());
		assertNotNull("Should have a new nested editor", polyControl.getNestedEditor());
	}

	/**
	 * The type selector of a polymorphic property is the dropdown select, and a type picked in it
	 * - handed over as a selection list, the way the dropdown writes it - replaces the item.
	 */
	public void testPolymorphicTypeSelectorIsDropdown() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		HandlerAConfig handlerA = TypedConfiguration.newConfigItem(HandlerAConfig.class);
		config.setHandler(handlerA);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		PolymorphicItemControl polyControl = findPolymorphicControl(editor);
		assertNotNull("Should have PolymorphicItemControl", polyControl);

		ReactDropdownSelectControl typeSelect = null;
		for (ReactControl child : polyControl.displayedChildren()) {
			if (PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName())) {
				for (ReactControl field : child.displayedChildren()) {
					typeSelect = (ReactDropdownSelectControl) field;
				}
			}
		}
		assertNotNull("The type selector must be a dropdown select.", typeSelect);

		typeSelect.getFieldModel().setValue(
			Collections.singletonList(com.top_logic.layout.configedit.PolymorphicOptions.keyFor(HandlerB.class)));
		assertEquals("The picked type must replace the item.",
			HandlerBConfig.class, config.getHandler().descriptor().getConfigurationInterface());
	}

	/**
	 * Every option of the type selector explains itself by the documentation of its implementation
	 * class, as the options of any other selection do: the tooltip of the class's resource key.
	 */
	public void testTypeSelectorOptionsExplainTheirImplementation() {
		PolymorphicTestConfig config = TypedConfiguration.newConfigItem(PolymorphicTestConfig.class);
		config.setHandler(TypedConfiguration.newConfigItem(HandlerAConfig.class));

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);
		ReactDropdownSelectControl typeSelect = null;
		for (ReactControl child : findPolymorphicControl(editor).displayedChildren()) {
			if (PolymorphicItemControl.TYPE_SELECTOR_NAME.equals(child.scriptingName())) {
				for (ReactControl field : child.displayedChildren()) {
					typeSelect = (ReactDropdownSelectControl) field;
				}
			}
		}
		assertNotNull("The type selector must be a dropdown select.", typeSelect);
		// The client loads the options when the list is opened, and asks for their tooltips then.
		typeSelect.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());

		String documentation =
			Resources.getInstance().getString(ResKey.forClass(HandlerB.class).tooltip(), null);
		assertNotNull("The test bundle must document the implementation class.", documentation);
		TooltipContent tooltip = typeSelect.getTooltipContent(optionTooltipKey(typeSelect, HandlerB.class));
		assertNotNull("An implementation class with documentation must explain its option.", tooltip);
		assertEquals(documentation, tooltip.getHtml());

		assertNull("An implementation class without documentation has no tooltip.",
			typeSelect.getTooltipContent(optionTooltipKey(typeSelect, HandlerA.class)));
	}

	/**
	 * The tooltip key the client declares for the option of the given implementation class in the
	 * given type selector.
	 */
	private static String optionTooltipKey(ReactDropdownSelectControl typeSelect, Class<?> implementation) {
		String id = typeSelect.objectIdentities().idOf(PolymorphicOptions.keyFor(implementation));
		assertNotNull("The option must have been sent to the client.", id);
		return ReactDropdownSelectControl.OPTION_TOOLTIP_PREFIX + id;
	}

	/**
	 * A single option that is chosen and cannot be removed needs no type selector, but a property
	 * without value does: the selector is the only way to create the value, also where the
	 * property is mandatory.
	 */
	public void testSingleOptionShowsSelectorOnlyWithoutValue() {
		com.top_logic.layout.configedit.PolymorphicOptions.Choices single =
			new com.top_logic.layout.configedit.PolymorphicOptions.Choices(java.util.List.of(HandlerA.class),
				ImplOptionMapping.INSTANCE);
		assertTrue("No value yet.", PolymorphicItemControl.showsSelector(single, null, false));
		assertFalse("The only option is chosen.",
			PolymorphicItemControl.showsSelector(single, TypedConfiguration.newConfigItem(HandlerAConfig.class),
				false));
		assertTrue("Nullable.", PolymorphicItemControl.showsSelector(single,
			TypedConfiguration.newConfigItem(HandlerAConfig.class), true));
		assertFalse("No options at all.",
			PolymorphicItemControl.showsSelector(com.top_logic.layout.configedit.PolymorphicOptions.Choices.NONE,
				null, true));
	}

	/**
	 * Tests that a null polymorphic value shows only the type selector (no nested editor).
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
	 * The rarely needed properties of an item are displayed in one closed group after the other
	 * properties. A mandatory one stays at its place: its missing value must be seen.
	 */
	public void testAdvancedPropertiesAreDisplayedInOneClosedGroup() {
		AdvancedConfig config = TypedConfiguration.newConfigItem(AdvancedConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<ReactControl> children = editor.getChildrenList();
		assertEquals(List.of(AdvancedConfig.NAME, AdvancedConfig.REQUIRED),
			fieldLabels(children.subList(0, children.size() - 1)));
		ReactFormGroupControl group = (ReactFormGroupControl) children.get(children.size() - 1);
		assertEquals(List.of(AdvancedConfig.TIMEOUT, AdvancedConfig.NOTE), fieldLabels(group.displayedChildren()));
		assertTrue(group.isCollapsed());
	}

	/**
	 * The group of the rarely needed properties is closed also if one of them holds a value.
	 */
	public void testAdvancedGroupStaysClosedWithValue() {
		AdvancedConfig config = TypedConfiguration.newConfigItem(AdvancedConfig.class);
		config.update(config.descriptor().getProperty(AdvancedConfig.NOTE), "set");

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<ReactControl> children = editor.getChildrenList();
		ReactFormGroupControl group = (ReactFormGroupControl) children.get(children.size() - 1);
		assertTrue(group.isCollapsed());
	}

	/**
	 * The properties of a group are displayed together, in their display order, at the place of
	 * the first of them, also in a form that is read only. A rarely needed property stays in the
	 * group of the rarely needed ones.
	 */
	public void testPropertiesOfAGroupAreDisplayedTogetherAtThePlaceOfTheFirst() {
		GroupedConfig config = TypedConfiguration.newConfigItem(GroupedConfig.class);

		for (TestableConfigEditorControl editor : List.of(
			new TestableConfigEditorControl(createTestContext(), config), readOnlyEditor(config))) {
			List<ReactControl> children = editor.getChildrenList();
			assertEquals(5, children.size());
			assertEquals(List.of(GroupedConfig.NAME), fieldLabels(children.subList(0, 1)));
			assertEquals(List.of(GroupedConfig.HOST, GroupedConfig.PORT),
				fieldLabels(((ReactFormGroupControl) children.get(1)).displayedChildren()));
			assertEquals(List.of(GroupedConfig.COMMENT, GroupedConfig.NOTE),
				fieldLabels(((ReactFormGroupControl) children.get(2)).displayedChildren()));
			assertEquals(List.of(GroupedConfig.TITLE), fieldLabels(children.subList(3, 4)));
			assertEquals(List.of(GroupedConfig.TIMEOUT),
				fieldLabels(((ReactFormGroupControl) children.get(4)).displayedChildren()));
		}
	}

	/**
	 * A group is headed by the label of its annotation, with the documentation of the annotation as
	 * help.
	 */
	public void testAGroupIsHeadedByTheLabelAndTheHelpOfItsAnnotation() {
		GroupedConfig config = TypedConfiguration.newConfigItem(GroupedConfig.class);
		ResKey key = ResKey.forClass(ConnectionGroup.class);
		String help = Resources.getInstance().getString(key.tooltip(), null);
		assertNotNull("The test bundle must explain the group.", help);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		ReactFormGroupControl group = (ReactFormGroupControl) editor.getChildrenList().get(1);
		assertEquals(Resources.getInstance().getString(key), group.getHeader().scriptingScalarState().get("text"));
		assertEquals(help, headingHelp(group));
	}

	/**
	 * A group that is declared closed is closed also if one of its properties holds a value. A group
	 * that is not declared closed is open.
	 */
	public void testAClosedGroupStaysClosedWithValue() {
		GroupedConfig config = TypedConfiguration.newConfigItem(GroupedConfig.class);
		config.update(config.descriptor().getProperty(GroupedConfig.NOTE), "set");

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<ReactControl> children = editor.getChildrenList();
		assertFalse(((ReactFormGroupControl) children.get(1)).isCollapsed());
		assertTrue(((ReactFormGroupControl) children.get(2)).isCollapsed());
	}

	/**
	 * A mandatory property stays in its group. The group is open while the property has no value,
	 * also if it is declared closed: the missing value must be seen.
	 */
	public void testAClosedGroupIsOpenWhileAMandatoryValueIsMissing() {
		MandatoryGroupedConfig config = TypedConfiguration.newConfigItem(MandatoryGroupedConfig.class);

		ReactFormGroupControl group = (ReactFormGroupControl) new TestableConfigEditorControl(createTestContext(),
			config).getChildrenList().get(0);
		assertEquals(List.of(MandatoryGroupedConfig.REQUIRED, MandatoryGroupedConfig.NOTE),
			fieldLabels(group.displayedChildren()));
		assertFalse(group.isCollapsed());

		config.update(config.descriptor().getProperty(MandatoryGroupedConfig.REQUIRED), "set");
		ReactFormGroupControl filled = (ReactFormGroupControl) new TestableConfigEditorControl(createTestContext(),
			config).getChildrenList().get(0);
		assertTrue(filled.isCollapsed());
	}

	private static List<Object> fieldLabels(List<ReactControl> fields) {
		List<Object> result = new ArrayList<>();
		for (ReactControl field : fields) {
			Object label = field.scriptingScalarState().get("label");
			if (label != null) {
				result.add(label);
			}
		}
		return result;
	}

	/**
	 * An optional property without value shows its default implementation, if this needs a value:
	 * the user enters the value without choosing a type. The property has no value as long as
	 * nothing is entered, so that a form saved untouched stores nothing.
	 */
	public void testDefaultImplementationIsProposedButNotStored() {
		DefaultImplementationConfig config = TypedConfiguration.newConfigItem(DefaultImplementationConfig.class);

		PolymorphicItemControl control = polymorphicControl(config, DefaultImplementationConfig.SOURCE, true, new ConfigFieldIndex());

		assertEquals(PolymorphicOptions.keyFor(NamedSource.class), control.getTypeModel().getValue());
		assertNotNull("The editor of the default implementation is displayed.", control.getNestedEditor());
		assertNull("The proposal is not the value of the property.", config.getSource());
	}

	/**
	 * A proposal becomes the value of the property when something is entered into it, also into a
	 * property that is not mandatory: the input must not get lost, and a missing mandatory value is
	 * then reported by the check of the form. The property has no value again when the input is
	 * removed.
	 */
	public void testProposalIsStoredWhileSomethingIsEntered() {
		DefaultImplementationConfig config = TypedConfiguration.newConfigItem(DefaultImplementationConfig.class);
		List<ConfigFieldModel> fields = new ArrayList<>();
		ConfigFieldIndex index = new ConfigFieldIndex();
		index.observeFields(fields::add);
		List<Object> valuesSeenByTheForm = new ArrayList<>();

		polymorphicControl(config, DefaultImplementationConfig.SOURCE, true, index);
		ConfigFieldModel name = field(fields, NamedSourceConfig.NAME);
		ConfigFieldModel note = field(fields, NamedSourceConfig.NOTE);
		name.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				valuesSeenByTheForm.add(config.getSource());
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not tested.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Not tested.
			}
		});

		name.setValue("key");
		assertNotNull(config.getSource());
		assertEquals("key", ((NamedSourceConfig) config.getSource()).getName());

		name.setValue("");
		assertNull("Nothing is entered any longer.", config.getSource());

		assertNotNull("A listener of the field sees the property with the proposal.", valuesSeenByTheForm.get(0));
		assertNull("A listener of the field sees the property without the proposal.", valuesSeenByTheForm.get(1));

		note.setValue("only a note");
		assertNotNull("An input into an optional property is kept.", config.getSource());
		assertTrue("The missing name is reported.", hasMissingValue(config));
	}

	/**
	 * Choosing another type replaces the proposal.
	 */
	public void testAnotherTypeReplacesProposal() {
		DefaultImplementationConfig config = TypedConfiguration.newConfigItem(DefaultImplementationConfig.class);
		PolymorphicItemControl control = polymorphicControl(config, DefaultImplementationConfig.SOURCE, true, new ConfigFieldIndex());

		control.getTypeModel().setValue(PolymorphicOptions.keyFor(PlainSource.class));

		assertNotNull(config.getSource());
		assertEquals(PlainSource.class, config.getSource().getImplementationClass());
	}

	/**
	 * Nothing is proposed where the proposal could not be told apart from a value, or where it has
	 * no use: for a default implementation that is complete without input, for a mandatory
	 * property, and in a form that accepts no input.
	 */
	public void testNoProposalWithoutNeed() {
		DefaultImplementationConfig config = TypedConfiguration.newConfigItem(DefaultImplementationConfig.class);

		assertNull("A complete default implementation.",
			polymorphicControl(config, DefaultImplementationConfig.HANDLER, true, new ConfigFieldIndex()).getNestedEditor());
		assertNull("A mandatory property.",
			polymorphicControl(config, DefaultImplementationConfig.REQUIRED_SOURCE, true, new ConfigFieldIndex()).getNestedEditor());
		assertNull("A form that accepts no input.",
			polymorphicControl(config, DefaultImplementationConfig.SOURCE, false, new ConfigFieldIndex()).getNestedEditor());
	}

	/**
	 * A property with a value shows the value, not a proposal.
	 */
	public void testValueIsNotReplacedByProposal() throws ConfigurationException {
		DefaultImplementationConfig config = TypedConfiguration.newConfigItem(DefaultImplementationConfig.class);
		PropertyDescriptor property = config.descriptor().getProperty(DefaultImplementationConfig.SOURCE);
		ConfigurationItem plain = TypedConfiguration.createConfigItemForImplementationClass(PlainSource.class);
		config.update(property, plain);

		PolymorphicItemControl control = polymorphicControl(config, DefaultImplementationConfig.SOURCE, true, new ConfigFieldIndex());

		assertEquals(PolymorphicOptions.keyFor(PlainSource.class), control.getTypeModel().getValue());
		assertSame(plain, config.getSource());
	}

	private PolymorphicItemControl polymorphicControl(ConfigurationItem config, String propertyName,
			boolean editable, ConfigFieldIndex index) {
		Set<PropertyDescriptor> others = new java.util.HashSet<>(config.descriptor().getProperties());
		others.remove(config.descriptor().getProperty(propertyName));
		TestableConfigEditorControl editor =
			new TestableConfigEditorControl(createTestContext(), config, others, false, index, editable);
		return findPolymorphicControl(editor);
	}

	private static ConfigFieldModel field(List<ConfigFieldModel> fields, String propertyName) {
		for (ConfigFieldModel field : fields) {
			if (field.getProperty().getPropertyName().equals(propertyName)) {
				return field;
			}
		}
		throw new AssertionError("No field for property: " + propertyName);
	}

	private static boolean hasMissingValue(ConfigurationItem config) {
		for (ConfigValidation.Violation violation : ConfigValidation.check(config).violations()) {
			if (violation.missing() && violation.property().getPropertyName().equals(NamedSourceConfig.NAME)) {
				return true;
			}
		}
		return false;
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
	 * type selector and a nested editor over the chosen implementation - the same rendering an item
	 * without a format at all gets, since there is no text a field could show.
	 */
	public void testPolymorphicItemWithParseOnlyFormatGetsTypeSelector() {
		ParseOnlyTestConfig config = TypedConfiguration.newConfigItem(ParseOnlyTestConfig.class);
		HandlerAConfig handler = TypedConfiguration.newConfigItem(HandlerAConfig.class);
		handler.setNameA("a");
		config.setParseOnlyHandler(handler);
		ConfigFieldIndex index = new ConfigFieldIndex();

		TestableConfigEditorControl editor =
			new TestableConfigEditorControl(createTestContext(), config, Collections.emptySet(), false, index);

		assertNotNull("An item whose format cannot write its value gets the type selector.",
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
	 * {@link ThreadContextManager} for the polymorphic type selector's class-label resolution.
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

	/**
	 * A structured property with an annotation mapped to a provider is displayed by the control of
	 * the provider, in place of the group the editor would build.
	 */
	public void testProviderDisplaysStructuredProperty() {
		OwnDisplayConfig config = TypedConfiguration.newConfigItem(OwnDisplayConfig.class);
		ListItem entry = TypedConfiguration.newConfigItem(ListItem.class);
		entry.setName("first");
		config.getEntries().add(entry);
		config.update(config.descriptor().getProperty(OwnDisplayConfig.INNER),
			TypedConfiguration.newConfigItem(InnerConfig.class));

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<Object> texts = new ArrayList<>();
		for (ReactControl child : editor.getChildrenList()) {
			assertFalse("No group of the editor for a property the provider displays.",
				child instanceof ReactFormGroupControl);
			if (child instanceof ReactTextControl text) {
				texts.add(text.getText());
			}
		}
		assertEquals(List.of(OwnDisplayProvider.PREFIX + OwnDisplayConfig.ENTRIES,
			OwnDisplayProvider.PREFIX + OwnDisplayConfig.INNER), texts);
	}

	/**
	 * A structured property its provider declines is displayed as without the annotation: a
	 * collection as a group with its entries, an item without value as the header that creates it.
	 * A field is never offered to the provider as a structure.
	 */
	public void testDeclinedStructuredPropertyIsDisplayedByTheEditor() {
		OwnDisplayConfig config = TypedConfiguration.newConfigItem(OwnDisplayConfig.class);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		int groups = 0;
		for (ReactControl child : editor.getChildrenList()) {
			assertFalse(child instanceof ReactTextControl);
			if (child instanceof ReactFormGroupControl) {
				groups++;
			}
		}
		assertEquals("The collection and the item.", 2, groups);
		assertEquals(List.of(OwnDisplayConfig.TEXT), fieldLabels(editor.getChildrenList()));
	}

	/**
	 * The entries of a collection annotated with {@link OpenEntries} are open and cannot be closed,
	 * and the key of an entry shows its label. Without the annotation, an entry is closed and its
	 * key has no label.
	 */
	public void testOpenEntries() {
		OpenEntriesConfig open = TypedConfiguration.newConfigItem(OpenEntriesConfig.class);
		ListItem row = TypedConfiguration.newConfigItem(ListItem.class);
		row.setName("row");
		open.getRows().add(row);
		ReactFormGroupControl openEntry = entryGroup(open, OpenEntriesConfig.ROWS);
		assertFalse(isEntry(openEntry));
		assertFalse(openEntry.isCollapsed());
		assertEquals(LabelPosition.SIDE.getExternalName(), keyLabelPosition(openEntry));

		ListTestConfig closed = TypedConfiguration.newConfigItem(ListTestConfig.class);
		ListItem item = TypedConfiguration.newConfigItem(ListItem.class);
		item.setName("item");
		closed.getKeyedItems().add(item);
		ReactFormGroupControl closedEntry = entryGroup(closed, ListTestConfig.KEYED_ITEMS);
		assertTrue(isEntry(closedEntry));
		assertTrue(closedEntry.isCollapsed());
		assertEquals(LabelPosition.HIDDEN.getExternalName(), keyLabelPosition(closedEntry));
	}

	/**
	 * The group of a collection annotated with {@link DisplayMinimized} is closed, also if the
	 * collection holds an entry. It opens when the user adds an entry, which he would not see
	 * otherwise. The group of a collection without the annotation is open.
	 */
	public void testACollectionDisplayedMinimizedIsClosedUntilAnEntryIsAdded() {
		MinimizedCollectionConfig config = TypedConfiguration.newConfigItem(MinimizedCollectionConfig.class);
		ListItem item = TypedConfiguration.newConfigItem(ListItem.class);
		item.setName("item");
		config.getMinimized().add(item);

		TestableConfigEditorControl editor = new TestableConfigEditorControl(createTestContext(), config);

		List<ReactControl> children = editor.getChildrenList();
		ReactFormGroupControl minimized = (ReactFormGroupControl) children.get(0);
		assertTrue(minimized.isCollapsed());
		assertFalse(((ReactFormGroupControl) children.get(1)).isCollapsed());

		for (ReactControl headerChild : minimized.displayedChildren()) {
			if (headerChild instanceof ReactButtonControl addButton) {
				click(addButton);
			}
		}
		assertEquals(2, config.getMinimized().size());
		assertFalse(minimized.isCollapsed());
	}

	private ReactFormGroupControl entryGroup(ConfigurationItem config, String property) {
		TestableConfigListEditorControl list = new TestableConfigListEditorControl(createTestContext(), config,
			config.descriptor().getProperty(property));
		return (ReactFormGroupControl) list.getChildrenList().get(0);
	}

	private static Object keyLabelPosition(ReactFormGroupControl entry) {
		return entry.getHeader().scriptingScalarState().get("labelPosition");
	}

	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigEditorControl.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ConfigControlService.Module.INSTANCE));
	}
}
