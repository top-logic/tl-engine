/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import static com.top_logic.build.maven.sbom.report.ReportFixture.*;
import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.ExternalReference;
import org.cyclonedx.model.Property;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.report.LibraryChange.Type;

/**
 * Test case for {@link LibraryChange}, {@link HtmlReportWriter} and {@link CsvReportWriter}.
 */
public class TestReportWriters {

	private static final String SCRIPT = "\"'><script>alert(1)</script>";

	/** Directory for the files written. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	private final ReportFixture _fixture = new ReportFixture();

	private final Library _core = _fixture.module("core", true);

	/** All kinds of changes are found, modules of the project are none. */
	@Test
	public void testChanges() throws IOException {
		Library direct = library("direct", "1", "MIT");
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, library("same", "1", "MIT")),
			chain(_core, direct, library("transitive", "1", "MIT")), chain(_core, library("version", "2", "MIT")),
			chain(_core, library("version", "3", "MIT")), chain(_core, library("license", "1", "BUSL-1.1")),
			chain(_core, library("all", "2", null)));
		Component formerModule = library("former", "1", "MIT").getComponent();
		formerModule.addProperty(new Property(ProjectModule.MODULE_PROPERTY, ProjectModule.DELIVERED));
		List<Component> previous = List.of(Library.ofModule(model("core")).getComponent(), formerModule,
			previous("same", "1", "MIT"), previous("version", "1", "MIT"), previous("license", "1", "MIT"),
			previous("all", "1", "MIT"), previous("removed", "1", "MIT"));

		List<LibraryChange> changes = LibraryChange.compare(_fixture.report(), Area.PRODUCTION, previous);
		assertEquals(List.of(
			new LibraryChange(Area.PRODUCTION, Type.ADDED, "lib:direct", "", "1", false,
				List.of("core", "lib:direct 1")),
			new LibraryChange(Area.PRODUCTION, Type.ADDED, "lib:transitive", "", "1", true,
				List.of("core", "lib:direct 1", "lib:transitive 1")),
			new LibraryChange(Area.PRODUCTION, Type.REMOVED, "lib:removed", "1", "", false, List.of()),
			new LibraryChange(Area.PRODUCTION, Type.VERSION_CHANGED, "lib:all", "1", "2", false,
				List.of("core", "lib:all 2")),
			new LibraryChange(Area.PRODUCTION, Type.VERSION_CHANGED, "lib:version", "1", "2, 3", false,
				List.of("core", "lib:version 2")),
			new LibraryChange(Area.PRODUCTION, Type.LICENSE_CHANGED, "lib:all", "MIT", "none", false,
				List.of("core", "lib:all 2")),
			new LibraryChange(Area.PRODUCTION, Type.LICENSE_CHANGED, "lib:license", "MIT", "BUSL-1.1", false,
				List.of("core", "lib:license 1"))),
			changes);

		String html = html(changes);
		assertTrue(html.contains("new transitive"));
		assertTrue(html.contains("license changed"));
	}

	private static Component previous(String name, String version, String license) {
		return library(name, version, license).getComponent();
	}

	/** Metadata cannot inject markup or scripts into the page. */
	@Test
	public void testHostileMetadata() throws IOException {
		Library library = library("x" + SCRIPT, "1" + SCRIPT, "MIT" + SCRIPT, null);
		Component component = library.getComponent();
		component.setDescription(SCRIPT + "\u0000\uD800");
		component.setPublisher(SCRIPT);
		component.addProperty(new Property(Library.UNDETERMINED_PROPERTY, SCRIPT));
		website(component, "javascript:alert(1)");
		Library other = library("other", "1", "MIT");
		website(other.getComponent(), "https://example.org/\" onclick=\"alert(1)");
		Library safe = library("safe", "1", "MIT");
		website(safe.getComponent(), "https://example.org/?a=1&b=2");
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, library), chain(_core, other),
			chain(_core, safe));

		String html = html(null);
		assertFalse(html.contains("<script>alert"));
		assertEquals("Only the own script.", html.indexOf("<script"), html.lastIndexOf("<script"));
		assertFalse(html.contains("href=\"javascript:"));
		assertEquals("No other link than the safe one.", html.indexOf("href=\"http"), html.lastIndexOf("href=\"http"));
		assertFalse(html.contains("\u0000"));
		assertTrue(html.contains("href=\"https://example.org/?a=1&amp;b=2\""));
		assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
	}

	private static void website(Component component, String url) {
		ExternalReference reference = new ExternalReference();
		reference.setType(ExternalReference.Type.WEBSITE);
		reference.setUrl(url);
		component.addExternalReference(reference);
	}

	private String html(List<LibraryChange> changes) throws IOException {
		File file = _tmp.newFile();
		new HtmlReportWriter(_fixture.report(), changes, null).write(file);
		return Files.readString(file.toPath());
	}

	/** No value is taken for a formula, and each library is a single line. */
	@Test
	public void testCsv() throws IOException {
		Library library = library("=HYPERLINK(\"http://example.org\";\"x\")", "+1", "@SUM(1)\r\n=1", null);
		library.getComponent().setPublisher("M\u00FCller; S\u00F6hne");
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, library));
		File file = _tmp.newFile();
		new CsvReportWriter(';').write(file, _fixture.report().getEntries());

		String csv = Files.readString(file.toPath(), StandardCharsets.UTF_8);
		assertEquals("Byte order mark", '\uFEFF', csv.charAt(0));
		List<CSVRecord> records = new ArrayList<>();
		try (Reader in = new StringReader(csv.substring(1));
				CSVParser parser = CSVFormat.EXCEL.builder().setDelimiter(';').get().parse(in)) {
			parser.forEach(records::add);
		}
		assertEquals(2, records.size());
		assertEquals(2, csv.lines().count());
		CSVRecord header = records.get(0);
		CSVRecord values = records.get(1);
		assertEquals(header.size(), values.size());
		assertEquals("'=HYPERLINK(\"http://example.org\";\"x\")", values.get(2));
		assertEquals("'+1", values.get(3));
		assertEquals("'@SUM(1) =1", values.get(8));
		assertEquals("M\u00FCller; S\u00F6hne", values.get(10));
	}

	/** Leading whitespace and full-width characters do not hide a formula. */
	@Test
	public void testFormula() {
		assertEquals("'=1", CsvReportWriter.protect("=1"));
		assertEquals("'=1", CsvReportWriter.protect(" \t\r\n=1"));
		assertEquals("'-1", CsvReportWriter.protect("-1"));
		assertEquals("'\uFF1D1", CsvReportWriter.protect("\uFF1D1"));
		assertEquals("'\uFF1D1", CsvReportWriter.protect("\u00A0\uFF1D1"));
		assertEquals("1=1", CsvReportWriter.protect("1=1"));
		assertEquals("", CsvReportWriter.protect(" "));
	}

}
