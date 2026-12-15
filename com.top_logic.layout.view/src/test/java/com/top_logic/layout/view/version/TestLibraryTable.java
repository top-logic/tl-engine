/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.version;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.version.Version;
import com.top_logic.basic.version.model.VersionInfo;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactLinkControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactValueListControl;
import com.top_logic.layout.react.control.table.CellControlFactory;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.util.Resources;

/**
 * Tests the rows and columns of the {@link LibraryTable}, the header {@link ApplicationInfo} built
 * from the version data of an application, and the label of the About dialog.
 */
public class TestLibraryTable extends TestCase {

	/** Version data of an application with two dependencies. */
	private static final String VERSION_DATA = """
			{
				"groupId": "com.example",
				"artifactId": "my-app",
				"version": "1.1",
				"name": "My App",
				"description": "An application.",
				"url": "https://app.example.com/",
				"organization": {"name": "Example Corp", "url": "https://www.example.com"},
				"licenses": [{"name": "MIT", "url": "https://opensource.org/license/mit"}],
				"buildQualifier": "2026-12-01T07:50:57Z",
				"dependencies": [
					{
						"groupId": "org.example.lib",
						"artifactId": "first-lib",
						"version": "2.0",
						"name": "First Library",
						"description": "The first library.",
						"url": "https://first.example.org/",
						"organization": {"name": "First Org", "url": "https://first-org.example.org"},
						"licenses": [
							{"name": "Apache-2.0", "url": "https://www.apache.org/licenses/LICENSE-2.0"},
							{"name": "EPL-2.0", "url": "https://www.eclipse.org/legal/epl-2.0/"}
						]
					},
					{
						"groupId": "org.example.other",
						"artifactId": "second-lib",
						"version": "3.1"
					}
				]
			}
			""";

	/** The About dialog as tl-layout-view ships it, read from this module's web application. */
	private static final String ABOUT_VIEW = "src/main/webapp/WEB-INF/views/about.view.xml";

	/** The user menu as tl-layout-view ships it, read from this module's web application. */
	private static final String USER_MENU_VIEW = "src/main/webapp/WEB-INF/views/user-menu.view.xml";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The table has a row for each dependency and one for the application, each with name,
	 * version, licenses and manufacturer.
	 */
	public void testRowsOfTwoDependencies() {
		List<VersionInfo> rows = LibraryTable.rows(version(VERSION_DATA));
		assertEquals(2, rows.size());

		VersionInfo first = rows.get(0);
		assertEquals("First Library", text(LibraryTable.NAME_COLUMN, first));
		assertEquals("2.0", text(LibraryTable.VERSION_COLUMN, first));
		assertEquals("Apache-2.0, EPL-2.0", text(LibraryTable.LICENSE_COLUMN, first));
		assertEquals("First Org", text(LibraryTable.ORGANIZATION_COLUMN, first));

		VersionInfo second = rows.get(1);
		assertEquals("A dependency without name is named by its artifact ID.", "second-lib",
			text(LibraryTable.NAME_COLUMN, second));
		assertEquals("3.1", text(LibraryTable.VERSION_COLUMN, second));
		assertEquals("", text(LibraryTable.LICENSE_COLUMN, second));
		assertEquals("A dependency without organization is named by its reversed group ID.", "other.example.org",
			text(LibraryTable.ORGANIZATION_COLUMN, second));

	}

	/** The application itself is no row: it heads the dialog by its title. */
	public void testApplicationNotListed() {
		Version version = version(VERSION_DATA);
		List<VersionInfo> rows = LibraryTable.rows(version);
		assertEquals(List.of("first-lib", "second-lib"), rows.stream().map(VersionInfo::getArtifactId).toList());
		assertFalse(rows.contains(version.getInfo()));
	}

	/** Name and manufacturer link to their home pages, the licenses to their texts. */
	public void testLinks() {
		List<VersionInfo> rows = LibraryTable.rows(version(VERSION_DATA));
		VersionInfo first = rows.get(0);

		ReactLinkControl name = (ReactLinkControl) cell(LibraryTable.NAME_COLUMN, first);
		assertEquals("First Library", name.getText());
		assertEquals("https://first.example.org/", name.getAddress());
		assertTrue("A link opens in a window of its own.", name.isNewWindow());

		ReactLinkControl organization = (ReactLinkControl) cell(LibraryTable.ORGANIZATION_COLUMN, first);
		assertEquals("First Org", organization.getText());
		assertEquals("https://first-org.example.org", organization.getAddress());

		assertEquals(List.of("https://www.apache.org/licenses/LICENSE-2.0", "https://www.eclipse.org/legal/epl-2.0/"),
			first.getLicenses().stream().map(VersionDisplay::licenseText).toList());

		VersionInfo second = rows.get(1);
		assertEquals("A dependency without home page is shown without link.", "",
			((ReactLinkControl) cell(LibraryTable.NAME_COLUMN, second)).getAddress());
		assertEquals("", ((ReactLinkControl) cell(LibraryTable.ORGANIZATION_COLUMN, second)).getAddress());
	}

	/**
	 * Several licenses are shown in one cell the way a table shows several values of a cell: as a
	 * read-only value list, which the table keeps on one line; the cell names all of them in its
	 * tooltip.
	 */
	public void testLicenseCell() {
		VersionInfo first = LibraryTable.rows(version(VERSION_DATA)).get(0);

		ReactControl licenses = cell(LibraryTable.LICENSE_COLUMN, first);
		assertTrue("Licenses are shown as a value list, not " + licenses.getClass().getName(),
			licenses instanceof ReactValueListControl);
		assertEquals("Apache-2.0, EPL-2.0", column(LibraryTable.LICENSE_COLUMN).renderCell(first).tooltip());
	}

	/** The table offers its filter bar with the search field unless configured otherwise. */
	public void testSearchOffered() {
		LibraryTable.Config config = TypedConfiguration.newConfigItem(LibraryTable.Config.class);
		assertTrue(config.getFilterBar());
	}

	/** Only web addresses are linked. */
	public void testWebAddress() {
		assertEquals("https://www.example.com", VersionDisplay.webAddress(" https://www.example.com "));
		assertEquals("http://www.example.com/x", VersionDisplay.webAddress("http://www.example.com/x"));
		assertNull(VersionDisplay.webAddress(null));
		assertNull(VersionDisplay.webAddress(""));
		assertNull(VersionDisplay.webAddress("www.example.com"));
		assertNull(VersionDisplay.webAddress("javascript:alert(1)"));
		assertNull(VersionDisplay.webAddress("ftp://ftp.example.com/"));
		assertNull(VersionDisplay.webAddress("${project.url}"));
	}

	/**
	 * The header shows the title of the application - not the name from its version data - and its
	 * version number without the time of the build, its description, manufacturer and license.
	 */
	public void testHeader() {
		Version version = version(VERSION_DATA);
		assertTrue(version.hasVersionData());
		assertEquals("My Application 1.1", ApplicationInfo.title("My Application", version));

		List<ReactControl> parts = ApplicationInfo.parts(_context, version);
		assertEquals(4, parts.size());
		assertEquals(applicationTitle() + " 1.1", ((ReactTextControl) parts.get(0)).getText());
		assertEquals("An application.", ((ReactTextControl) parts.get(1)).getText());
	}

	/** Without version data, the header shows the title and says that there is no version data. */
	public void testWithoutVersionData() {
		Version version = new Version(null);
		assertFalse(version.hasVersionData());

		assertEquals(List.of(), LibraryTable.rows(version));
		assertEquals("My Application", ApplicationInfo.title("My Application", version));

		List<ReactControl> parts = ApplicationInfo.parts(_context, version);
		assertEquals(2, parts.size());
		assertEquals(applicationTitle(), ((ReactTextControl) parts.get(0)).getText());
		assertEquals(Resources.getInstance().getString(I18NConstants.NO_VERSION_DATA),
			((ReactTextControl) parts.get(1)).getText());
	}

	/**
	 * The views name the About entry and dialog with the encoded form of
	 * {@link I18NConstants#ABOUT__APPLICATION} filled with the
	 * {@link com.top_logic.layout.I18NConstants#APPLICATION_TITLE title of the application}, which
	 * reads "About" followed by that title.
	 */
	public void testAboutLabel() throws IOException {
		ResKey about = I18NConstants.ABOUT__APPLICATION.fill(com.top_logic.layout.I18NConstants.APPLICATION_TITLE);
		String encoded = ResKey.encode(about);
		assertEquals(Resources.getInstance().getString(about),
			Resources.getInstance().getString(ResKey.decode(encoded)));
		assertTrue(Resources.getInstance().getString(ResKey.decode(encoded)).endsWith(" " + applicationTitle()));

		String attribute = "key=\"" + encoded + "\"";
		assertTrue("Dialog title", Files.readString(Path.of(ABOUT_VIEW)).contains("<title " + attribute + "/>"));
		String menu = Files.readString(Path.of(USER_MENU_VIEW));
		assertEquals("Entry of the account menu and of the anonymous menu, tooltip of the anonymous menu.", 3,
			menu.split(Pattern.quote(attribute), -1).length - 1);
	}

	private static String applicationTitle() {
		return Resources.getInstance().getString(com.top_logic.layout.I18NConstants.APPLICATION_TITLE);
	}

	private static Version version(String json) {
		return new Version(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
	}

	private static Column<VersionInfo, ?> column(String name) {
		return LibraryTable.columns().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
	}

	/** The text the given column shows for the given row, the one a search finds it by. */
	private static String text(String column, VersionInfo row) {
		return column(column).searchText(row);
	}

	/** The control the given column shows for the given row. */
	private ReactControl cell(String column, VersionInfo row) {
		CellContent content = column(column).renderCell(row);
		return ((CellControlFactory) ((CellContent.Raw) content).payload()).create(_context);
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module and the resources the texts are resolved
	 * with.
	 */
	public static Test suite() throws ModuleException {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestLibraryTable.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
