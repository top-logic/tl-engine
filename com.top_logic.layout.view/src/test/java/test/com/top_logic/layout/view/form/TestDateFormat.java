/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.format.DecimalFormatDefinition;
import com.top_logic.basic.format.PatternBasedFormatDefinition;
import com.top_logic.basic.format.SimpleDateFormatDefinition;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.ConfigType;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.ui.Format;
import com.top_logic.model.annotate.ui.FormatBase;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.ComparableColumnFilter;

/**
 * Test for the format a point in time is displayed in: the {@link Format} annotation of the
 * attribute, the one of its type, or the user's default format, and its use for the cells of a
 * column and the bounds of its filter.
 */
public class TestDateFormat extends TestCase {

	/** The pattern of the format annotated at the type. */
	private static final String TYPE_PATTERN = "yyyy-MM";

	/** The pattern of the format annotated at an attribute. */
	private static final String ATTRIBUTE_PATTERN = "yyyy/MM/dd HH:mm";

	/** The type the attributes under test belong to. */
	private TLClass _rowType;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test.dateFormat");
		_rowType = TLModelUtil.addClass(module, "Row");

		TLPrimitive date = dateType(module, "Date", null);
		TLPrimitive dateTime = dateType(module, "DateTime", "DATE_TIME");
		TLPrimitive stamp = dateType(module, "Stamp", "DATE_TIME");
		stamp.setAnnotation(customDate(TYPE_PATTERN));

		addProperty("day", date);
		addProperty("time", dateType(module, "Time", "TIME"));
		addProperty("timestamp", dateTime);
		addProperty("timestampCustom", dateTime).setAnnotation(customDate(ATTRIBUTE_PATTERN));
		addProperty("stamp", stamp);
		addProperty("stampCustom", stamp).setAnnotation(customDate("dd.MM."));
		addProperty("broken", dateTime).setAnnotation(decimal("#0.00"));
		addProperty("days", date).setMultiple(true);

		TLProperty daysCustom = addProperty("daysCustom", date);
		daysCustom.setAnnotation(customDate(ATTRIBUTE_PATTERN));
		daysCustom.setMultiple(true);
	}

	public void testAnUnannotatedAttributeUsesTheUsersFormat() {
		assertEquals("A date is shown in the user's date format.",
			HTMLFormatter.getInstance().getDateFormat(), dateFormat("day"));
		assertEquals("A date with a time of day is shown in the user's date-time format.",
			HTMLFormatter.getInstance().getDateTimeFormat(), dateFormat("timestamp"));
	}

	public void testAnAnnotatedAttributeIsWrittenInItsFormat() throws ParseException {
		DateFormat format = dateFormat("timestampCustom");
		Date value = format.parse("2026/09/17 10:23");
		assertEquals("2026/09/17 10:23", format.format(value));
	}

	public void testTheTypeAnnotationAppliesWhereTheAttributeHasNone() {
		assertEquals(TYPE_PATTERN, pattern(dateFormat("stamp")));
	}

	public void testTheAttributeAnnotationWinsOverTheType() {
		assertEquals("dd.MM.", pattern(dateFormat("stampCustom")));
	}

	public void testAFormatThatWritesNoDatesFallsBackToTheUsersFormat() {
		assertEquals("A misconfigured attribute still shows its value.",
			HTMLFormatter.getInstance().getDateTimeFormat(), dateFormat("broken"));
	}

	public void testACollectionOfDatesIsWrittenInTheFormatOfOneDate() {
		assertEquals("Every point in time of the collection is shown in the user's date format.",
			HTMLFormatter.getInstance().getDateFormat(), dateFormat("days"));
		assertEquals("...and an annotated format applies to each of them, too.",
			ATTRIBUTE_PATTERN, pattern(dateFormat("daysCustom")));
	}

	/**
	 * A cell holding several points in time writes each of them in the attribute's format and
	 * separates them, exactly as the value list displaying them does.
	 */
	public void testACollectionOfDatesIsSearchedByAllOfItsValues() throws ParseException {
		DateFormat format = dateFormat("daysCustom");
		Date first = format.parse("2026/09/17 10:23");
		Date second = format.parse("2026/10/01 08:00");

		assertEquals("2026/09/17 10:23, 2026/10/01 08:00",
			column("daysCustom").searchText(List.of(first, second)));
	}

	public void testAFilterBoundIsAcceptedInTheAnnotatedAndInTheDefaultFormat() throws ParseException {
		BoundCodec<Date> codec = boundCodec(column("timestampCustom"));
		DateFormat format = dateFormat("timestampCustom");
		Date value = format.parse("2026/09/17 10:23");

		assertEquals("A bound is written the way the column shows its values.",
			"2026/09/17 10:23", codec.format(value));
		assertEquals("A bound typed the way the column shows its values is accepted.",
			value, codec.parse("2026/09/17 10:23"));
		assertEquals("A bound typed in the user's default format is accepted as well.",
			value, codec.parse(HTMLFormatter.getInstance().getDateTimeFormat().format(value)));
		assertNull("Text in neither format is no bound.", codec.parse("17.9.2026, 10 o'clock"));
	}

	/** A bound the filter shows or stores is read back as the same bound, in every language. */
	public void testAFilterBoundIsReadBackAsWritten() {
		Date value = new Date(1780315200000L);
		for (Locale locale : List.of(Locale.GERMANY, Locale.US)) {
			inLocale(locale, () -> {
				for (String attribute : List.of("day", "time", "timestamp", "timestampCustom")) {
					BoundCodec<Date> codec = boundCodec(column(attribute));
					String message = attribute + " in " + locale;

					String text = codec.format(value);
					Date bound = codec.parse(text);
					assertNotNull(message + ": " + text, bound);
					assertEquals(message, text, codec.format(bound));
					assertEquals(message, bound, codec.fromJson(codec.toJson(bound)));
				}
			});
		}
	}

	/**
	 * A day annotated with a format in the time zone of the user is displayed, typed, and stored as
	 * filter bound as the same day for every user, while such a format applies to a point in time.
	 */
	public void testAFormatInTheTimeZoneOfTheUser() {
		TLPrimitive date = (TLPrimitive) part("day").getType();
		TLPrimitive dateTime = (TLPrimitive) part("timestamp").getType();
		addProperty("userDay", date).setAnnotation(inUserTimeZone(ATTRIBUTE_PATTERN));
		addProperty("userTime", dateTime).setAnnotation(inUserTimeZone(ATTRIBUTE_PATTERN));

		LocalDateTime local = LocalDate.of(2026, 12, 24).atStartOfDay();
		DistinctTimeZones.forEachUser(() -> {
			Date day = DistinctTimeZones.inSystemZone(local);
			assertEquals("2026/12/24 00:00", dateFormat("userDay").format(day));
			assertEquals("2026/12/24 00:00", column("userDay").searchText(day));
			BoundCodec<Date> codec = boundCodec(column("userDay"));
			assertEquals(day, codec.parse("2026/12/24 00:00"));
			assertEquals("2026-12-24", codec.toJson(day));
			assertEquals(day, codec.fromJson("2026-12-24"));

			Date time = DistinctTimeZones.inUserZone(local);
			assertEquals("2026/12/24 00:00", dateFormat("userTime").format(time));
			assertEquals("2026-12-24T00:00", boundCodec(column("userTime")).toJson(time));

			Date systemTime = DistinctTimeZones.inSystemZone(local);
			BoundCodec<Date> systemCodec = boundCodec(column("timestampCustom"));
			for (DateFormat format : FieldControlService.dateInputFormats(part("timestampCustom"),
				part("timestampCustom").getType())) {
				assertEquals("All formats have the time zone of the display.", TimeZones.systemTimeZone(),
					format.getTimeZone());
			}
			assertEquals("2026-12-24T00:00", systemCodec.toJson(systemTime));
			assertEquals(systemTime, systemCodec.fromJson("2026-12-24T00:00"));
		});
	}

	/** A typed bound is a date that exists, its year may have two digits. */
	public void testATypedFilterBound() {
		inLocale(Locale.GERMANY, () -> {
			BoundCodec<Date> codec = boundCodec(column("day"));
			assertNull(codec.parse("31.02.2026"));
			assertNull(codec.parse("01.06.2026abc"));
			assertEquals("2026-06-01", codec.toJson(codec.parse("1.6.26")));
		});
		inLocale(Locale.US, () -> {
			BoundCodec<Date> codec = boundCodec(column("timestamp"));
			assertEquals("2026-06-01T14:30", codec.toJson(codec.parse("6/1/26 2:30 PM")));
		});
	}

	/** Runs the given check with the given language of the user. */
	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	public void testACellIsSearchedByTheTextItShows() throws ParseException {
		Date value = dateFormat("timestampCustom").parse("2026/09/17 10:23");
		assertEquals("2026/09/17 10:23", column("timestampCustom").searchText(value));
	}

	private DateFormat dateFormat(String attribute) {
		return FieldControlService.dateFormat(part(attribute));
	}

	private static String pattern(DateFormat format) {
		assertTrue("Expected a pattern-based format, got: " + format, format instanceof SimpleDateFormat);
		return ((SimpleDateFormat) format).toPattern();
	}

	/**
	 * The type-derived column over the given attribute, whose rows are the cell values themselves.
	 */
	private Column<Object, ?> column(String attribute) {
		return ColumnProviderService.getInstance().createColumn(attribute, ResKey.text(attribute),
			ColumnType.of(part(attribute)), row -> row);
	}

	@SuppressWarnings("unchecked")
	private static BoundCodec<Date> boundCodec(Column<Object, ?> column) {
		ComparableColumnFilter<Date> filter = (ComparableColumnFilter<Date>) column.filter().get();
		return filter.codec();
	}

	private TLStructuredTypePart part(String attribute) {
		TLStructuredTypePart part = _rowType.getPart(attribute);
		assertNotNull("No attribute '" + attribute + "' in the test model.", part);
		return part;
	}

	private TLProperty addProperty(String name, TLPrimitive valueType) {
		return TLModelUtil.addProperty(_rowType, name, valueType);
	}

	/**
	 * A datatype holding a point in time, annotated as the given configuration type.
	 *
	 * @param configType
	 *        The {@link ConfigType} value, or {@code null} for a plain date, which needs none.
	 */
	private static TLPrimitive dateType(TLModule module, String name, String configType)
			throws ConfigurationException {
		TLPrimitive type = TLModelUtil.addDatatype(module, module, name, Kind.DATE, directMapping(Date.class));
		if (configType != null) {
			ConfigType annotation = TypedConfiguration.newConfigItem(ConfigType.class);
			annotation.setValue(configType);
			type.setAnnotation(annotation);
		}
		return type;
	}

	/** A {@link Format} annotation writing dates in the given pattern. */
	private static Format customDate(String pattern) {
		return format(SimpleDateFormatDefinition.Config.class, pattern);
	}

	/** A {@link Format} annotation writing dates in the given pattern in the time zone of the user. */
	private static Format inUserTimeZone(String pattern) {
		Format result = customDate(pattern);
		((SimpleDateFormatDefinition.Config) result.getDefinition()).setUserTimeZone(true);
		return result;
	}

	/** A {@link Format} annotation writing numbers in the given pattern. */
	private static Format decimal(String pattern) {
		return format(DecimalFormatDefinition.Config.class, pattern);
	}

	private static Format format(Class<? extends ConfigurationItem> definitionType, String pattern) {
		ConfigurationItem definition = TypedConfiguration.newConfigItem(definitionType);
		definition.update(definition.descriptor().getProperty(PatternBasedFormatDefinition.Config.PATTERN), pattern);
		Format annotation = TypedConfiguration.newConfigItem(Format.class);
		annotation.update(annotation.descriptor().getProperty(FormatBase.DEFINITION), definition);
		return annotation;
	}

	/**
	 * A mapping storing the values as they are, as the core datatypes of that application type use
	 * it.
	 */
	private static StorageMapping<?> directMapping(Class<?> applicationType) throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), applicationType);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Test suite requiring the {@link ColumnProviderService} that builds the columns under test and
	 * the {@link AttributeSettings} its display of an attribute value consults.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestDateFormat.class,
				ThreadContextManager.Module.INSTANCE,
				TimeZones.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE));
	}

}
