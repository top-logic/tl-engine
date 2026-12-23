/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;

import javax.xml.stream.XMLStreamException;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutComponent.Config;
import com.top_logic.mig.html.layout.LayoutConstants;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.SimpleComponent;
import com.top_logic.mig.html.layout.TLLayout;

/**
 * Tests the {@link LayoutStorage}.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public class TestLayoutStorage extends BasicTestCase {

	private static final String TEST_CONTENT = "test-content";

	private static final String TEST_CHANGED_CONTENT = "test-changed-content";

	private static final String LAYOUT_FILENAME = "newLayout.layout.xml";

	/**
	 * Maximum time in milliseconds to wait for {@link LayoutStorage} to reflect a change in the
	 * file system.
	 */
	private static final long UPDATE_TIMEOUT_MS = 10000;

	/**
	 * Time in milliseconds between two queries of {@link LayoutStorage} while waiting for a change.
	 */
	private static final long POLL_INTERVAL_MS = 20;

	/**
	 * Tests if the storage updates incremental on filesystem events.
	 */
	public void testIncrementalUpdates() throws IOException, InterruptedException, ConfigurationException {
		File newFile = null;

		try {
			assertNull(LayoutStorage.getInstance().getLayout(LAYOUT_FILENAME));

			newFile = writeLayoutIntoFilesystem(LAYOUT_FILENAME, TEST_CONTENT);
			waitForLayout(LAYOUT_FILENAME, TEST_CONTENT);

			writeLayoutIntoFilesystem(LAYOUT_FILENAME, TEST_CHANGED_CONTENT);
			waitForLayout(LAYOUT_FILENAME, TEST_CHANGED_CONTENT);

			assertTrue(newFile.delete());
			waitForLayout(LAYOUT_FILENAME, null);
		} finally {
			if (newFile != null && newFile.exists()) {
				newFile.delete();
			}
		}
	}

	/**
	 * Queries {@link LayoutStorage} until the layout with the given key has the expected content.
	 * 
	 * <p>
	 * The file system watcher reports changes asynchronously. Each access to
	 * {@link LayoutStorage#getLayout(String)} applies the changes reported so far.
	 * </p>
	 *
	 * @param expectedContent
	 *        The expected content of the layout, or {@code null} if the layout is expected to be
	 *        missing.
	 */
	private void waitForLayout(String layoutKey, String expectedContent)
			throws InterruptedException, ConfigurationException {
		long deadline = System.currentTimeMillis() + UPDATE_TIMEOUT_MS;
		while (true) {
			String content = layoutContent(layoutKey);
			if (StringServices.equals(expectedContent, content)) {
				return;
			}
			if (System.currentTimeMillis() >= deadline) {
				fail("Layout '" + layoutKey + "' not updated within " + UPDATE_TIMEOUT_MS + "ms: expected "
					+ describe(expectedContent) + " but was " + describe(content) + ".");
			}
			Thread.sleep(POLL_INTERVAL_MS);
		}
	}

	private static String describe(String content) {
		return content == null ? "missing layout" : "content '" + content + "'";
	}

	/**
	 * The content of the layout with the given key, or {@code null} if there is no such layout.
	 */
	private String layoutContent(String layoutKey) throws ConfigurationException {
		TLLayout layout = LayoutStorage.getInstance().getLayout(layoutKey);
		if (layout == null) {
			return null;
		}
		Config config = layout.get();
		assertInstanceof(config, SimpleComponent.Config.class);
		return ((SimpleComponent.Config) config).getContent();
	}

	private File writeLayoutIntoFilesystem(String layoutKey, String content) throws IOException, FileNotFoundException {
		File newFile = new File(FileManager.getInstance().getIDEFile(LayoutConstants.LAYOUT_BASE_RESOURCE), layoutKey);

		newFile.createNewFile();

		SimpleComponent.Config config = TypedConfiguration.newConfigItem(SimpleComponent.Config.class);
		config.setContent(content);

		writeConfigTo(newFile, config);

		return newFile;
	}

	private void writeConfigTo(File file, LayoutComponent.Config config) throws IOException, FileNotFoundException {
		try (FileOutputStream fout = new FileOutputStream(file)) {
			try (Writer out = new OutputStreamWriter(fout, StringServices.CHARSET_UTF_8)) {
				try (ConfigurationWriter confWriter = new ConfigurationWriter(out)) {
					confWriter.write(LayoutComponent.Config.COMPONENT, LayoutComponent.Config.class, config);
				}
			} catch (XMLStreamException exception) {
				throw new IOException(exception);
			}
		}
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestLayoutStorage}.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestLayoutStorage.class);
		test = ServiceTestSetup.createSetup(TestLayoutStorage.class, LayoutStorage.Module.INSTANCE);
		return WebappFileManagerTestSetup.setup(KBSetup.getSingleKBTest(test));
	}

}
