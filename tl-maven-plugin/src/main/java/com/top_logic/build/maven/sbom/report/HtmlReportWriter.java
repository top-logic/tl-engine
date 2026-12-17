/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import org.cyclonedx.model.Component;

import com.top_logic.build.maven.sbom.Library;

/**
 * Writer of a {@link DependencyReport} as a single HTML file without external resources.
 *
 * <p>
 * All texts from the metadata of libraries are untrusted: They are only written as text and attribute
 * values through an {@link XMLStreamWriter}, which escapes them. Only web addresses become links. In
 * addition, the content security policy of the page allows no script except its own one.
 * </p>
 */
public class HtmlReportWriter {

	private static final String STYLE_RESOURCE = "dependency-report.css";

	private static final String SCRIPT_RESOURCE = "dependency-report.js";

	private static final Pattern WEB_ADDRESS = Pattern.compile("https?://[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);

	/** Characters XML does not allow, not even escaped. */
	private static final Pattern INVALID_CHARACTERS =
		Pattern.compile("[^\\x09\\x0A\\x0D\\x20-\\x{D7FF}\\x{E000}-\\x{FFFD}\\x{10000}-\\x{10FFFF}]");

	private static final String PATH_SEPARATOR = " \u203A ";

	private static final String CLASS = "class";

	private static final String FILTER_CLASS = "filter";

	private static final String NUMBER_CLASS = "number";

	private final DependencyReport _report;

	private final List<LibraryChange> _changes;

	private final Instant _timestamp;

	private final StringWriter _buffer = new StringWriter();

	private final XMLStreamWriter _out;

	/**
	 * Creates a {@link HtmlReportWriter}.
	 *
	 * @param changes
	 *        The changes against an earlier state, <code>null</code> if there is nothing to compare
	 *        with.
	 * @param timestamp
	 *        The creation time to write to the report, <code>null</code> to write none.
	 */
	public HtmlReportWriter(DependencyReport report, List<LibraryChange> changes, Instant timestamp) {
		_report = report;
		_changes = changes;
		_timestamp = timestamp;
		try {
			// The implementation of the JDK, other ones write an empty element without end tag.
			_out = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(_buffer);
		} catch (XMLStreamException ex) {
			throw new IllegalStateException("Cannot create a writer: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Writes the report to the given file.
	 */
	public void write(File file) throws IOException {
		try {
			writePage();
			_out.close();
		} catch (XMLStreamException ex) {
			throw new IOException("Cannot write '" + file + "': " + ex.getMessage(), ex);
		}
		Files.writeString(file.toPath(), _buffer.toString(), StandardCharsets.UTF_8);
	}

	private void writePage() throws XMLStreamException, IOException {
		Component project = _report.getProject();
		String title = "Dependency report of " + project.getName() + " " + project.getVersion();
		String style = resource(STYLE_RESOURCE);
		String script = resource(SCRIPT_RESOURCE);

		_out.writeDTD("<!DOCTYPE html>");
		begin("html", "lang", "en");
		begin("head");
		empty("meta", "charset", "UTF-8");
		empty("meta", "http-equiv", "Content-Security-Policy", "content",
			"default-src 'none'; style-src 'sha256-" + hash(style) + "'; script-src 'sha256-" + hash(script) + "'");
		empty("meta", "name", "viewport", "content", "width=device-width, initial-scale=1");
		element("title", title);
		raw("style", style);
		end();

		begin("body");
		element("h1", title);
		if (_timestamp != null) {
			element("p", "Created: " + _timestamp);
		}
		writeNavigation();
		writeSummary();
		writeCritical();
		writeLicenses();
		writeSeveralVersions();
		writeChanges();
		writeProblems();
		writeModules();
		writeLibraries();
		raw("script", script);
		end();
		end();
	}

	private void writeNavigation() throws XMLStreamException {
		String[][] sections = { { "summary", "Summary" }, { "critical", "To be examined" }, { "licenses", "Licenses" },
			{ "versions", "Several versions" }, { "changes", "Changes" }, { "problems", "Problems" },
			{ "modules", "Modules" }, { "libraries", "All libraries" } };
		begin("nav");
		for (String[] section : sections) {
			element("a", section[1], "href", "#" + section[0]);
		}
		end();
	}

	private void writeSummary() throws XMLStreamException {
		section("summary", "Summary");
		paragraph("Production is everything a delivered module ships: its dependencies in the scopes compile and "
			+ "runtime, NPM packages and third-party code in its sources. Build is what is only used to build and "
			+ "test. A library used for both counts as production. Direct libraries are used by a module of the "
			+ "project itself, transitive ones only through another library.");

		table(false, "Area", "Kind", "Direct", "Transitive", "Versions", "Libraries");
		for (Area area : Area.values()) {
			List<LibraryEntry> entries = _report.getEntries(area);
			for (LibraryKind kind : LibraryKind.values()) {
				writeCounts(area.getId(), kind.getLabel(), null,
					entries.stream().filter(entry -> entry.getKind() == kind).toList());
			}
			writeCounts(area.getId(), "all", "total", entries);
		}
		writeCounts("all", "all", "total", _report.getEntries());
		endTable();
		paragraph("Versions counts each version of a library, Libraries counts a library once. "
			+ "A library with one version in production and another one in build appears in both rows.");
		end();
	}

	private void writeCounts(String area, String kind, String rowClass, List<LibraryEntry> entries)
			throws XMLStreamException {
		if (entries.isEmpty()) {
			return;
		}
		if (rowClass == null) {
			begin("tr");
		} else {
			begin("tr", CLASS, rowClass);
		}
		cell(area);
		cell(kind);
		long direct = entries.stream().filter(LibraryEntry::isDirect).count();
		number(direct);
		number(entries.size() - direct);
		number(entries.size());
		number(entries.stream().map(LibraryEntry::getKey).distinct().count());
		end();
	}

	private void writeCritical() throws XMLStreamException {
		List<LibraryEntry> entries = _report.getCriticalEntries();
		section("critical", "To be examined (" + entries.size() + ")");
		paragraph("Production libraries with a strong copyleft, other, or undetermined license, and those whose "
			+ "version or origin is not known.");
		if (!entries.isEmpty()) {
			table(true, "Category", "License", "Library", "Version", "Kind", "Directly used by", "Path",
				"Undetermined");
			for (LibraryEntry entry : entries) {
				begin("tr");
				category(entry.getLicenseCategory());
				cell(license(entry));
				libraryName(entry);
				cell(entry.getVersion());
				cell(entry.getKind().getLabel());
				names(entry.getDirectModules());
				cell(entry.isDirect() ? "" : String.join(PATH_SEPARATOR, entry.getPath()));
				cell(entry.getUndetermined());
				end();
			}
			endTable();
		}
		end();
	}

	private static String license(LibraryEntry entry) {
		return entry.getLicense().isEmpty() ? "none" : entry.getLicense();
	}

	private void writeLicenses() throws XMLStreamException {
		section("licenses", "Licenses");
		paragraph("An expression with OR is in the category of its most permissive license, one with AND in that of its "
			+ "strictest license. Several licenses in the POM of a Maven artifact are alternatives (OR).");
		table(false, "Category", "Production", "Build");
		for (LicenseCategory category : LicenseCategory.values()) {
			begin("tr");
			category(category);
			for (Area area : Area.values()) {
				number(count(_report.getEntries(area), entry -> entry.getLicenseCategory() == category));
			}
			end();
		}
		endTable();

		table(true, "Category", "License", "Production", "Build", "Libraries");
		LicenseCategory[] categories = LicenseCategory.values();
		Arrays.sort(categories, Comparator.reverseOrder());
		for (LicenseCategory category : categories) {
			for (Map.Entry<String, List<LibraryEntry>> license : _report.getLicenses(category).entrySet()) {
				List<LibraryEntry> entries = license.getValue();
				begin("tr");
				category(category);
				cell(license(entries.get(0)));
				for (Area area : Area.values()) {
					number(count(entries, entry -> entry.getArea() == area));
				}
				names(entries.stream().map(entry -> entry.getName() + " " + entry.getVersion()).toList());
				end();
			}
		}
		endTable();
		end();
	}

	private static long count(List<LibraryEntry> entries, Predicate<LibraryEntry> filter) {
		return entries.stream().filter(filter).count();
	}

	private void writeSeveralVersions() throws XMLStreamException {
		List<List<LibraryEntry>> libraries = _report.getSeveralVersions();
		section("versions", "Libraries in several versions (" + libraries.size() + ")");
		if (!libraries.isEmpty()) {
			table(true, "Library", "Version", "Area", "Directly used by", "Used by");
			for (List<LibraryEntry> versions : libraries) {
				for (LibraryEntry entry : versions) {
					begin("tr");
					libraryName(entry);
					cell(entry.getVersion());
					cell(entry.getArea().getId());
					names(entry.getDirectModules());
					names(entry.getModules());
					end();
				}
			}
			endTable();
		}
		end();
	}

	private void writeChanges() throws XMLStreamException {
		section("changes", "Changes" + (_changes == null ? "" : " (" + _changes.size() + ")"));
		if (_changes == null) {
			paragraph("No earlier bill of materials was given to compare with.");
		} else if (_changes.isEmpty()) {
			paragraph("There are no changes.");
		} else {
			paragraph("An added transitive library was not chosen by the project itself, but came with another library.");
			table(true, "Area", "Change", "Library", "Before", "Now", "Usage", "Path");
			for (LibraryChange change : _changes) {
				boolean marked = change.type() == LibraryChange.Type.ADDED && change.transitive();
				if (marked) {
					begin("tr", CLASS, "marked");
				} else {
					begin("tr");
				}
				cell(change.area().getId());
				cell(change.type().getLabel());
				cell(change.name());
				cell(change.oldValue());
				cell(change.newValue());
				cell(change.type() == LibraryChange.Type.REMOVED ? ""
					: marked ? "new transitive" : change.transitive() ? "transitive" : "direct");
				cell(String.join(PATH_SEPARATOR, change.path()));
				end();
			}
			endTable();
		}
		end();
	}

	private void writeProblems() throws XMLStreamException {
		List<Problem> problems = _report.getProblems();
		section("problems", "Problems (" + problems.size() + ")");
		if (problems.isEmpty()) {
			paragraph("Everything could be resolved.");
		} else {
			paragraph("The report is incomplete:");
			table(true, "Module or library", "Problem");
			for (Problem problem : problems) {
				begin("tr");
				cell(problem.subject());
				cell(problem.message());
				end();
			}
			endTable();
		}
		end();
	}

	private void writeModules() throws XMLStreamException {
		List<ProjectModule> modules = _report.getModules();
		section("modules", "Modules (" + modules.size() + ")");
		paragraph("What a module that is not delivered requires is part of the build area.");
		table(true, "Module", "Classification", "Reason");
		for (ProjectModule module : modules) {
			begin("tr");
			cell(module.name());
			cell(module.delivered() ? ProjectModule.DELIVERED : ProjectModule.NOT_DELIVERED);
			cell(module.reason());
			end();
		}
		endTable();
		end();
	}

	private void writeLibraries() throws XMLStreamException {
		List<LibraryEntry> entries = new ArrayList<>(_report.getCriticalEntries());
		_report.getEntries().stream()
			.filter(entry -> entry.getArea() != Area.PRODUCTION || !entry.isCritical())
			.forEach(entries::add);
		section("libraries", "All libraries (" + entries.size() + ")");
		table(true, "Library", "Version", "Area", "Kind", "Usage", "Directly used by", "Used by", "Path", "License",
			"Category", "Manufacturer", "Website", "Package URL");
		for (LibraryEntry entry : entries) {
			begin("tr");
			libraryName(entry);
			cell(entry.getVersion());
			cell(entry.getArea().getId());
			cell(entry.getKind().getLabel());
			cell(entry.isDirect() ? "direct" : "transitive");
			names(entry.getDirectModules());
			names(entry.getModules());
			cell(entry.isDirect() ? "" : String.join(PATH_SEPARATOR, entry.getPath()));
			cell(license(entry));
			category(entry.getLicenseCategory());
			cell(entry.getManufacturer());
			begin("td");
			link(entry.getWebsite());
			end();
			cell(entry.getPackageUrl());
			end();
		}
		endTable();
		end();
	}

	private void section(String id, String title) throws XMLStreamException {
		begin("section", "id", id);
		element("h2", title);
	}

	private void paragraph(String text) throws XMLStreamException {
		element("p", text);
	}

	/**
	 * Starts a table with the given columns.
	 *
	 * @param filter
	 *        Whether the script adds fields to filter the rows.
	 */
	private void table(boolean filter, String... columns) throws XMLStreamException {
		if (filter) {
			begin("table", CLASS, FILTER_CLASS);
		} else {
			begin("table");
		}
		begin("thead");
		begin("tr");
		for (String column : columns) {
			element("th", column);
		}
		end();
		end();
		begin("tbody");
	}

	private void endTable() throws XMLStreamException {
		end();
		end();
	}

	private void cell(String text) throws XMLStreamException {
		element("td", text);
	}

	private void number(long value) throws XMLStreamException {
		element("td", Long.toString(value), CLASS, NUMBER_CLASS);
	}

	private void category(LicenseCategory category) throws XMLStreamException {
		element("td", category.getLabel(), CLASS, category.getId());
	}

	private void libraryName(LibraryEntry entry) throws XMLStreamException {
		String description = entry.getComponent().getDescription();
		if (Library.isBlank(description)) {
			cell(entry.getName());
		} else {
			element("td", entry.getName(), "title", description.strip());
		}
	}

	/**
	 * Writes a cell with the given names, long lists are collapsed.
	 */
	private void names(Collection<String> names) throws XMLStreamException {
		String text = String.join(", ", names);
		if (names.size() <= 3) {
			cell(text);
			return;
		}
		begin("td");
		begin("details");
		element("summary", Integer.toString(names.size()));
		text(text);
		end();
		end();
	}

	private void link(String address) throws XMLStreamException {
		if (WEB_ADDRESS.matcher(address).matches()) {
			element("a", address, "href", address, "rel", "noopener noreferrer");
		} else {
			text(address);
		}
	}

	private void element(String name, String text, String... attributes) throws XMLStreamException {
		begin(name, attributes);
		text(text);
		end();
	}

	private void begin(String name, String... attributes) throws XMLStreamException {
		_out.writeStartElement(name);
		attributes(attributes);
	}

	private void empty(String name, String... attributes) throws XMLStreamException {
		_out.writeEmptyElement(name);
		attributes(attributes);
	}

	private void attributes(String... attributes) throws XMLStreamException {
		for (int n = 0; n < attributes.length; n += 2) {
			_out.writeAttribute(attributes[n], valid(attributes[n + 1]));
		}
	}

	private void text(String text) throws XMLStreamException {
		_out.writeCharacters(valid(text));
	}

	private void end() throws XMLStreamException {
		_out.writeEndElement();
	}

	/**
	 * Writes an element with contents the HTML parser does not decode.
	 */
	private void raw(String name, String contents) throws XMLStreamException {
		begin(name);
		_out.writeCharacters("");
		_out.flush();
		_buffer.write(contents);
		end();
	}

	private static String valid(String text) {
		return INVALID_CHARACTERS.matcher(text).replaceAll("\uFFFD");
	}

	private static String resource(String name) throws IOException {
		try (InputStream in = HtmlReportWriter.class.getResourceAsStream(name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static String hash(String contents) {
		try {
			return Base64.getEncoder()
				.encodeToString(
					MessageDigest.getInstance("SHA-256").digest(contents.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
