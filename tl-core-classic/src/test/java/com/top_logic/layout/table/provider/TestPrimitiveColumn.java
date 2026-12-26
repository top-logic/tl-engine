/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import java.time.LocalDateTime;
import java.util.Date;

import junit.framework.Test;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.tool.export.ValueRenderContext;

import com.top_logic.base.office.excel.ExcelDates;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.format.DateStyle;
import com.top_logic.basic.format.DateTimeFormatDefinition;
import com.top_logic.basic.format.PatternBasedFormatDefinition;
import com.top_logic.basic.format.SimpleDateFormatDefinition;
import com.top_logic.basic.format.TimeFormatDefinition;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.table.model.ColumnConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.table.provider.generic.ConfiguredColumnInfoProvider;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.annotate.ui.Format;
import com.top_logic.model.annotate.ui.FormatBase;
import com.top_logic.model.annotate.ui.TLColumnInfo;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.ConcreteTypeContext;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.model.util.TLTypeContext;
import com.top_logic.tool.export.DateExcelCellRenderer;

/**
 * Test of the Excel export of dates in a {@link PrimitiveColumn}.
 */
public class TestPrimitiveColumn extends BasicTestCase {

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	private DistinctTimeZones _zones;

	private TLPrimitive _type;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_zones = new DistinctTimeZones();
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "test.primitiveColumn");
		_type = TLModelUtil.addDatatype(module, module, "Date", Kind.DATE);
	}

	@Override
	protected void tearDown() throws Exception {
		_type = null;
		_zones.restore();
		super.tearDown();
	}

	/** Without a format, the day is displayed and exported. */
	public void testDay() {
		assertDay(export(column()));
	}

	/** An annotation configuring other aspects of the column does not change the export. */
	public void testDayWithColumnInfo() {
		ConfiguredColumnInfoProvider provider = new ConfiguredColumnInfoProvider(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			TypedConfiguration.newConfigItem(TLColumnInfo.class));
		provider.setBaseInfo(column());
		assertDay(export(provider.createColumnInfo(context(), label())));
	}

	private static void assertDay(ExcelValue value) {
		assertEquals(DAY, ExcelDates.toLocalDateTime(value.getValue()));
		assertEquals(ExcelValue.DATE_FORMAT_STANDARD, value.getDateFormat());
	}

	/** A format showing the time of day only. */
	public void testTime() {
		TimeFormatDefinition.Config definition = TypedConfiguration.newConfigItem(TimeFormatDefinition.Config.class);
		definition.update(definition.descriptor().getProperty("style"), DateStyle.SHORT);
		annotateFormat(definition);
		LocalDateTime time = LocalDateTime.of(1970, 1, 1, 10, 30);
		ExcelValue value = export(column(), DistinctTimeZones.inUserZone(time));
		assertEquals(time, ExcelDates.toLocalDateTime(value.getValue()));
		assertEquals(DateExcelCellRenderer.TIME_FORMAT, value.getDateFormat());
	}

	/** A format showing date and time. */
	public void testDateTime() {
		annotateFormat(TypedConfiguration.newConfigItem(DateTimeFormatDefinition.Config.class));
		ExcelValue value = export(column());
		assertEquals(DAY.plusDays(1).withHour(2).withMinute(30), ExcelDates.toLocalDateTime(value.getValue()));
		assertEquals(ExcelValue.DATE_TIME_FORMAT_STANDARD, value.getDateFormat());
	}

	/** A pattern is converted to an Excel format. */
	public void testPattern() {
		ConfigurationItem definition = TypedConfiguration.newConfigItem(SimpleDateFormatDefinition.Config.class);
		definition.update(definition.descriptor().getProperty(PatternBasedFormatDefinition.Config.PATTERN),
			"d. MMMMM y");
		annotateFormat(definition);
		ExcelValue value = export(column());
		assertEquals(DAY, ExcelDates.toLocalDateTime(value.getValue()));
		assertTrue(value.getDateFormat(), value.getDateFormat().endsWith("d. MMMM yyyy;@"));
	}

	private void annotateFormat(ConfigurationItem definition) {
		Format annotation = TypedConfiguration.newConfigItem(Format.class);
		annotation.update(annotation.descriptor().getProperty(FormatBase.DEFINITION), definition);
		_type.setAnnotation(annotation);
	}

	private PrimitiveColumn column() {
		return new PrimitiveColumn(context(), _type.getKind(), label(), null, null);
	}

	private TLTypeContext context() {
		return new ConcreteTypeContext(_type, false, false);
	}

	private static ResKey label() {
		return ResKey.forTest("column");
	}

	/** Exports a time in the evening of {@link #DAY}, when the user has the next day already. */
	private static ExcelValue export(ColumnInfo info) {
		return export(info, DistinctTimeZones.inSystemZone(DAY.withHour(22)));
	}

	private static ExcelValue export(ColumnInfo info, Date value) {
		ColumnConfiguration column = TableConfigurationFactory.table().declareColumn("column");
		info.adapt(column);
		return column.getExcelRenderer().renderCell(new ValueRenderContext(value));
	}

	/**
	 * The suite with the services needed for creating columns.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestPrimitiveColumn.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				TableConfigurationFactory.Module.INSTANCE));
	}

}
