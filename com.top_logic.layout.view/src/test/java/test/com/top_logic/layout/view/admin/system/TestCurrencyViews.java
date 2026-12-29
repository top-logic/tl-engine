/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.admin.system;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.view.TestAdministrationTabs;

import com.top_logic.base.services.CurrencySystem;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.format.NumberFormats;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.currency.Currency;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.CommandArguments;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.command.ViewExecutabilityRules;
import com.top_logic.layout.view.element.TabBarElement.TabConfig;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.form.NumberInputControlProvider;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.Format;
import com.top_logic.model.annotate.ui.FormatBase;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests the page of the currencies in the administration: a tab leads to it, its views are
 * instantiated, its commands create and delete a currency as they are configured, but do not delete the
 * system currency, and its fields and columns show the factor with all decimal places.
 *
 * <p>
 * The commands run for the root account and without a display; a confirmation asked for by a command
 * proceeds without a dialog.
 * </p>
 */
public class TestCurrencyViews extends BasicTestCase {

	/** The page with the list and the form of the currencies. */
	private static final String CURRENCIES = "admin/system/currencies.view.xml";

	/** The dialog creating a currency. */
	private static final String CREATE = "admin/system/create-currency.view.xml";

	/** Qualified name of the type of a currency. */
	private static final String TYPE = "tl.units:Currency";

	/** Channel of {@link #CURRENCIES} holding the selected currency. */
	private static final String CURRENCY = "currency";

	/** Channel of {@link #CREATE} receiving the created currency. */
	private static final String SELECTION = "selection";

	/** Code of a currency the {@link CurrencySystem} does not create. */
	private static final String CODE = "XTS";

	@Override
	protected void tearDown() throws Exception {
		Currency created = Currency.getCurrencyInstance(CODE);
		if (created != null) {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				created.tDelete();
				tx.commit();
			}
		}
		super.tearDown();
	}

	/** A single tab of the administration leads to the page. */
	public void testTab() throws Exception {
		List<TabConfig> tabs =
			all(TabConfig.class, ViewLoader.loadConfig(ViewLoader.fullPath(TestAdministrationTabs.ADMINISTRATION_VIEW)))
				.stream()
				// Not the tab of the section, which holds the tabs of its views.
				.filter(tab -> all(TabConfig.class, tab).size() == 1)
				.filter(tab -> all(ReferenceElement.Config.class, tab).stream()
					.anyMatch(reference -> ViewLoader.fullPath(CURRENCIES).equals(reference.getView().fullPath())))
				.toList();
		assertEquals(1, tabs.size());
		assertEquals("currencies", tabs.get(0).getId());
	}

	/** The views are instantiated, including the scripts of their elements and commands. */
	public void testInstantiation() throws Exception {
		for (String view : List.of(CURRENCIES, CREATE)) {
			ViewElement element = ViewLoader.loadView(ViewLoader.fullPath(view));
			assertNotNull(view, element);
		}
	}

	/** The command "Create" of the dialog stores the currency with its factor and selects it. */
	public void testCreate() throws Exception {
		TLObject model = TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(TYPE));
		model.tUpdateByName(Currency.NAME_ATTRIBUTE, CODE);
		model.tUpdateByName(Currency.FACTOR, Double.valueOf(0.92));
		model.tUpdateByName(Currency.FORMAT, "#,##0.00");
		model.tUpdateByName(Currency.SORT_ORDER, Integer.valueOf(1));

		ViewContext dialog = context(SELECTION);
		execute(CREATE, "Create", dialog, model);

		Currency created = Currency.getCurrencyInstance(CODE);
		assertNotNull(created);
		assertSame(created, channel(dialog, SELECTION).get());
		assertEquals(Double.valueOf(0.92), created.tValueByName(Currency.FACTOR));
	}

	/** The command "Delete" of the page deletes the selected currency and clears the selection. */
	public void testDelete() throws Exception {
		Currency currency;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			currency = Currency.createCurrency(CODE, 1);
			tx.commit();
		}
		ViewContext page = context(CURRENCY);
		channel(page, CURRENCY).set(currency);
		execute(CURRENCIES, "Delete", page, currency);

		assertNull(Currency.getCurrencyInstance(CODE));
		assertNull(channel(page, CURRENCY).get());
	}

	/**
	 * The command "Delete" is disabled for the system currency with the reason, and enabled for another
	 * currency.
	 */
	public void testSystemCurrencyIsKept() throws Exception {
		GenericViewCommand delete = command(CURRENCIES, "Delete");
		Currency system = Currency.getSystemCurrency();
		Currency other = Currency.getCurrencyInstance("USD");

		TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), () -> {
			ViewExecutabilityRule rule = ViewExecutabilityRules.withIntrinsicRule(context(CURRENCY), delete,
				ViewExecutabilityRule.ALWAYS_EXECUTABLE);

			ExecutableState refused = rule.isExecutable(system);
			assertTrue(refused.isDisabled());
			assertEquals(
				com.top_logic.knowledge.wrap.currency.I18NConstants.ERROR_SYSTEM_CURRENCY_CANNOT_BE_DELETED__CODE
					.fill(system.getName()),
				refused.getI18NReasonKey());

			assertTrue(rule.isExecutable(other).isExecutable());
			return null;
		});
	}

	/** List, form and create dialog write and read the factor with all its decimal places. */
	public void testFactorIsShownWithAllDecimals() throws Exception {
		List<AttributeColumn.Config> columns = all(AttributeColumn.Config.class, load(CURRENCIES)).stream()
			.filter(column -> Currency.FACTOR.equals(column.getAttribute()))
			.toList();
		assertEquals(1, columns.size());
		assertAllDecimals(columns.get(0).getAnnotation(Format.class));

		for (String view : List.of(CURRENCIES, CREATE)) {
			NumberInputControlProvider.Config input =
				(NumberInputControlProvider.Config) field(view, Currency.FACTOR).getInputControl();
			assertAllDecimals(input.getFormat());
		}
	}

	private static void assertAllDecimals(FormatBase config) throws Exception {
		java.text.Format format = TypedConfigUtil.createInstance(config.getDefinition())
			.newFormat(FormatterService.getInstance().getConfig(), TimeZone.getDefault(), Locale.GERMAN);
		assertEquals("0,0062", format.format(Double.valueOf(0.0062)));
		assertEquals("0,9234", format.format(Double.valueOf(0.9234)));
		assertEquals("1", format.format(Double.valueOf(1)));
		assertEquals("1234,5", format.format(Double.valueOf(1234.5)));

		assertEquals(Double.valueOf(0.0062), NumberFormats.parse(format, "0,0062"));
		assertNull("Wrong decimal separator.", NumberFormats.parse(format, "0.0062"));

		java.text.Format english = TypedConfigUtil.createInstance(config.getDefinition())
			.newFormat(FormatterService.getInstance().getConfig(), TimeZone.getDefault(), Locale.ENGLISH);
		assertEquals(Double.valueOf(0.0062), NumberFormats.parse(english, "0.0062"));
		assertNull("Wrong decimal separator.", NumberFormats.parse(english, "0,0062"));

		Double computed = Double.valueOf(1 / 1.087);
		assertEquals(computed, format.parseObject(format.format(computed)));
	}

	/** List, form and create dialog name the factor and the base currency alike. */
	public void testLabels() throws Exception {
		assertLabels(Currency.FACTOR, "Conversion factor", "Umrechnungsfaktor");
		assertLabels(Currency.BASE_FORMAT_REF, "Base currency", "Grundwährung");
	}

	/** The list starts with the name, which also sorts it, and ends with the sort order, written without grouping. */
	public void testColumns() throws Exception {
		List<AttributeColumn.Config> columns = all(AttributeColumn.Config.class, load(CURRENCIES));
		assertEquals(
			List.of(Currency.NAME_ATTRIBUTE, Currency.FACTOR, Currency.BASE_FORMAT_REF, Currency.FORMAT,
				Currency.SORT_ORDER),
			columns.stream().map(AttributeColumn.Config::getAttribute).toList());
		assertEquals(List.of(Currency.NAME_ATTRIBUTE),
			columns.stream().filter(column -> column.getSort() != null).map(AttributeColumn.Config::getAttribute)
				.toList());
		java.text.Format format =
			TypedConfigUtil.createInstance(columns.get(4).getAnnotation(Format.class).getDefinition())
				.newFormat(FormatterService.getInstance().getConfig(), TimeZone.getDefault(), Locale.GERMAN);
		assertEquals("2001", format.format(Integer.valueOf(2001)));
	}

	private static void assertLabels(String attribute, String english, String german) throws Exception {
		List<ResKey> labels = new ArrayList<>();
		for (AttributeColumn.Config column : all(AttributeColumn.Config.class, load(CURRENCIES))) {
			if (attribute.equals(column.getAttribute())) {
				labels.add(column.getLabel());
			}
		}
		labels.add(field(CURRENCIES, attribute).getLabel());
		labels.add(field(CREATE, attribute).getLabel());

		assertEquals(3, labels.size());
		for (ResKey label : labels) {
			assertEquals(english, Resources.getInstance(Locale.ENGLISH).getString(label));
			assertEquals(german, Resources.getInstance(Locale.GERMAN).getString(label));
		}
	}

	/** The only field of the given view displaying the given attribute. */
	private static FieldElement.Config field(String view, String attribute) throws Exception {
		List<FieldElement.Config> fields = all(FieldElement.Config.class, load(view)).stream()
			.filter(field -> attribute.equals(field.getAttribute()))
			.toList();
		assertEquals(1, fields.size());
		return fields.get(0);
	}

	private static ConfigurationItem load(String view) throws Exception {
		return ViewLoader.loadConfig(ViewLoader.fullPath(view));
	}

	/** The form shows at the field, before saving, that a value is not allowed. */
	public void testInvalidValues() throws Exception {
		TLObject model = TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(TYPE));
		model.tUpdateByName(Currency.NAME_ATTRIBUTE, "USD");
		model.tUpdateByName(Currency.FACTOR, Double.valueOf(0));
		model.tUpdateByName(Currency.FORMAT, "abc;;0.0.0");
		model.tUpdateByName(Currency.SORT_ORDER, Integer.valueOf(1));

		FormValidationModel validation = new FormValidationModel();
		validation.addOverlay(model, null);
		for (String attribute : List.of(Currency.NAME_ATTRIBUTE, Currency.FACTOR, Currency.FORMAT)) {
			assertFalse(attribute, validation.getValidation(model, model.tType().getPart(attribute)).isValid());
		}

		model.tUpdateByName(Currency.FACTOR, null);
		validation.revalidateAll();
		assertFalse("The factor is mandatory.",
			validation.getValidation(model, model.tType().getPart(Currency.FACTOR)).isValid());
	}

	private static ViewContext context(String channel) {
		ViewContext result =
			new DefaultViewContext(new DefaultReactContext("", "test", null, new ReactWindowRegistry("test")));
		result.registerChannel(channel, new DefaultViewChannel(channel));
		return result;
	}

	private static ViewChannel channel(ViewContext context, String name) {
		return context.resolveChannel(new ChannelRef(name));
	}

	/**
	 * Executes the command of the given view with the given English label as root.
	 */
	private static void execute(String viewRef, String label, ViewContext context, Object input) throws Exception {
		GenericViewCommand command = command(viewRef, label);
		TLContextManager.inPersonContext(PersonManager.getManager().getRoot(), () -> command.execute(context, input));
	}

	private static GenericViewCommand command(String viewRef, String label) throws Exception {
		Resources english = Resources.getInstance(Locale.ENGLISH);
		for (GenericViewCommand.Config command : all(GenericViewCommand.Config.class,
			ViewLoader.loadConfig(ViewLoader.fullPath(viewRef)))) {
			if (command.getLabel() != null && label.equals(english.getString(command.getLabel()))) {
				DefaultInstantiationContext context = new DefaultInstantiationContext(TestCurrencyViews.class);
				GenericViewCommand result = (GenericViewCommand) ActionScope.single(CommandArguments.DEFAULT_ARGUMENT)
					.bind(context).getInstance(command);
				context.checkErrors();
				return result;
			}
		}
		throw new AssertionError("No command '" + label + "' in '" + viewRef + "'.");
	}

	/** The configurations of the given kind in the given configuration tree. */
	private static <T> List<T> all(Class<T> kind, ConfigurationItem root) {
		List<T> result = new ArrayList<>();
		collect(kind, root, result);
		return result;
	}

	private static <T> void collect(Class<T> kind, Object value, List<T> result) {
		if (value instanceof Collection<?> entries) {
			for (Object entry : entries) {
				collect(kind, entry, result);
			}
		} else if (value instanceof ConfigurationItem item) {
			if (kind.isInstance(item)) {
				result.add(kind.cast(item));
			}
			for (PropertyDescriptor property : item.descriptor().getProperties()) {
				if (!property.isDerived() && !property.hasContainerAnnotation()) {
					collect(kind, item.value(property), result);
				}
			}
		}
	}

	/**
	 * The suite of tests.
	 *
	 * @implNote The scripts are compiled against the application model.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestCurrencyViews.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				PersonManager.Module.INSTANCE, CurrencySystem.Module.INSTANCE,
				FormatterService.Module.INSTANCE));
	}
}
