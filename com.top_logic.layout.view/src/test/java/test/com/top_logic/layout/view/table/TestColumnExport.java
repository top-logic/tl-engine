/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tool.export.ValueRenderContext;

import com.top_logic.base.office.excel.ExcelDates;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.format.DecimalFormatDefinition;
import com.top_logic.basic.format.PatternBasedFormatDefinition;
import com.top_logic.basic.format.SimpleDateFormatDefinition;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.annotation.ConfigType;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.TextInputControlProvider;
import com.top_logic.layout.view.table.ColumnBinding;
import com.top_logic.layout.view.table.ColumnExport;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationContainer;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.ui.Format;
import com.top_logic.model.annotate.ui.FormatBase;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.export.DateExcelCellRenderer;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.tool.export.FormattedValueExcelRenderer;

/**
 * Test for {@link ColumnExport#rendererFor(ColumnType)}: a date is exported as the column displays
 * it.
 */
@SuppressWarnings("javadoc")
public class TestColumnExport extends BasicTestCase {

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	/** The evening of {@link #DAY}, when the user has the next day already. */
	private static final LocalDateTime USER_TIME = LocalDateTime.of(2026, 3, 16, 2, 30);

	private DistinctTimeZones _zones;

	private TLPrimitive _type;

	private TLProperty _attribute;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_zones = new DistinctTimeZones();
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "test.columnExport");
		TLClass rowType = TLModelUtil.addClass(module, "Row");
		_type = TLModelUtil.addDatatype(module, module, "Date", Kind.DATE, null);
		_attribute = TLModelUtil.addProperty(rowType, "date", _type);
	}

	@Override
	protected void tearDown() throws Exception {
		_attribute = null;
		_type = null;
		_zones.restore();
		super.tearDown();
	}

	public void testDay() {
		assertExport(DAY, ExcelValue.DATE_FORMAT_STANDARD);
	}

	public void testDateTime() {
		annotateKind("DATE_TIME");
		assertExport(USER_TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD);
	}

	/** The settings of this kind of attribute contain a format showing hours and minutes. */
	public void testTime() {
		annotateKind("TIME");
		assertExport(USER_TIME, DateExcelCellRenderer.TIME_FORMAT);
	}

	public void testPatternOfAttribute() {
		_attribute.setAnnotation(pattern("d. MMMMM y"));
		assertPattern();
	}

	public void testPatternOfType() {
		_type.setAnnotation(pattern("d. MMMMM y"));
		assertPattern();
	}

	/** A column of a view has annotations of its own, which say nothing about the format. */
	public void testPatternOfNumberType() {
		TLPrimitive amount = TLModelUtil.addDatatype(_type.getModule(), _type.getModule(), "Amount", Kind.FLOAT, null);
		ColumnType column = new ColumnType(amount, false, AnnotationContainer.EMPTY, null, null);
		assertFalse(renderer(column) instanceof FormattedValueExcelRenderer);

		amount.setAnnotation(pattern(DecimalFormatDefinition.Config.class, "#,##0.00"));
		assertEquals("#,##0.00", numberFormat(column));

		AnnotationLookup own = AnnotationContainer.EMPTY.with(pattern(DecimalFormatDefinition.Config.class, "0.0"));
		assertEquals("The one of the column wins.", "0.0", numberFormat(column.annotatedBy(own)));
	}

	private static String numberFormat(ColumnType column) {
		return renderer(column).renderCell(new ValueRenderContext(Double.valueOf(1.5))).getDataFormat();
	}

	private void assertPattern() {
		ExcelValue value = export();
		assertEquals(DAY, ExcelDates.toLocalDateTime(value.getValue()));
		assertTrue(value.getDateFormat(), value.getDateFormat().endsWith("d. MMMM yyyy;@"));
	}

	/** A text displayed with its invisible characters named is exported the same way, any other one as it is. */
	public void testInvisibleCharacters() throws Exception {
		TLProperty text = TLModelUtil.addProperty(_attribute.getOwner(), "text",
			TLModelUtil.addDatatype(_type.getModule(), _type.getModule(), "Text", Kind.STRING, null));
		assertNull(renderer(text));

		TLInputControl control = TypedConfiguration.newConfigItem(TLInputControl.class);
		control.setImpl(TypedConfiguration.newConfigItem(TextInputControlProvider.Config.class));
		text.setAnnotation(control);
		assertNull(renderer(text));

		control = TypedConfiguration.newConfigItem(TLInputControl.class);
		TextInputControlProvider.Config marking =
			TypedConfiguration.newConfigItem(TextInputControlProvider.Config.class);
		marking.update(marking.descriptor().getProperty(TextInputControlProvider.Config.MARK_INVISIBLE), Boolean.TRUE);
		control.setImpl(marking);
		text.setAnnotation(control);
		assertEquals("safeU+202Egnp.exe",
			renderer(text).renderCell(new ValueRenderContext("safe\u202Egnp.exe")).getValue());
		assertEquals("", renderer(text).renderCell(new ValueRenderContext(null)).getValue());

		text.setMultiple(true);
		assertEquals("a; bU+200B",
			renderer(text).renderCell(new ValueRenderContext(List.of("a", "b\u200B"))).getValue());
	}

	/** Several values are joined by the renderer of the type or the default one. */
	public void testMultipleValues() {
		_attribute.setMultiple(true);
		assertNull(renderer());
	}

	private void assertExport(LocalDateTime expected, String format) {
		ExcelValue value = export();
		assertEquals(expected, ExcelDates.toLocalDateTime(value.getValue()));
		assertEquals(format, value.getDateFormat());
	}

	private ExcelValue export() {
		Date evening = DistinctTimeZones.inSystemZone(DAY.withHour(22));
		assertEquals(evening, DistinctTimeZones.inUserZone(USER_TIME));
		return renderer().renderCell(new ValueRenderContext(evening));
	}

	private ExcelCellRenderer renderer() {
		return renderer(_attribute);
	}

	private static ExcelCellRenderer renderer(TLStructuredTypePart attribute) {
		return renderer(ColumnType.of(attribute));
	}

	private static ExcelCellRenderer renderer(ColumnType type) {
		return new ColumnSetup("date", ResKey.forTest("date"), type, row -> row, null, ColumnBinding.TYPE_DERIVED, 0,
			null, null, null, false, ColumnExport.DEFAULT).exportRenderer();
	}

	private void annotateKind(String kind) {
		ConfigType annotation = TypedConfiguration.newConfigItem(ConfigType.class);
		annotation.setValue(kind);
		_type.setAnnotation(annotation);
	}

	private static Format pattern(String pattern) {
		return pattern(SimpleDateFormatDefinition.Config.class, pattern);
	}

	private static Format pattern(Class<? extends ConfigurationItem> definitionType, String pattern) {
		ConfigurationItem definition = TypedConfiguration.newConfigItem(definitionType);
		definition.update(definition.descriptor().getProperty(PatternBasedFormatDefinition.Config.PATTERN), pattern);
		Format annotation = TypedConfiguration.newConfigItem(Format.class);
		annotation.update(annotation.descriptor().getProperty(FormatBase.DEFINITION), definition);
		return annotation;
	}

	/** The suite with the services needed for displaying and exporting a column. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestColumnExport.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE));
	}

}
