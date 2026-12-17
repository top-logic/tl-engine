/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.Environment;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests {@link WriteResourceAction} with a temporary folder as development checkout.
 */
public class TestWriteResourceAction extends BasicTestCase {

	/** An existing resource in a folder the engine releases for writing. */
	private static final String RESOURCE = "/WEB-INF/data/sample.xml";

	/** An existing resource in a folder not released for writing. */
	private static final String UNRELEASED = "/WEB-INF/conf/sample.xml";

	private static final String OLD = "<old/>";

	private static final String NEW = "<new/>";

	private Path _checkout;

	private FileManager _fileManagerBefore;

	private String _modeBefore;

	/** What happened in the window and in the chain, in this order. */
	private final List<String> _log = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		File checkout = createdCleanTestDir(TestWriteResourceAction.class.getSimpleName());
		_checkout = checkout.toPath();
		for (String path : List.of(RESOURCE, UNRELEASED)) {
			Files.createDirectories(file(path).getParent());
			Files.writeString(file(path), OLD);
		}
		_fileManagerBefore = FileManager.setInstance(new DefaultFileManager(checkout));
		_modeBefore = System.getProperty(Environment.OPERATION_MODE);
		System.setProperty(Environment.OPERATION_MODE, Environment.OPERATION_MODE_DEVELOPMENT);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_modeBefore == null) {
			System.clearProperty(Environment.OPERATION_MODE);
		} else {
			System.setProperty(Environment.OPERATION_MODE, _modeBefore);
		}
		FileManager.setInstance(_fileManagerBefore);
		super.tearDown();
	}

	/**
	 * The value replaces the content of the file, the chain goes on with the value, and the user is
	 * told about the success once the chain has run.
	 */
	public void testWrites() throws IOException {
		BinaryData value = content(NEW);

		Object result = run(new WriteResourceAction(RESOURCE), value, log("next"));

		assertSame(value, result);
		assertEquals(NEW, Files.readString(file(RESOURCE)));
		assertEquals(List.of("next", "info"), _log);
	}

	/**
	 * Another spelling of the path writes the same file.
	 */
	public void testSpellingOfPath() throws IOException {
		run(new WriteResourceAction("WEB-INF/conf/../data//sample.xml"), content(NEW));

		assertEquals(NEW, Files.readString(file(RESOURCE)));
		assertEquals(OLD, Files.readString(file(UNRELEASED)));
	}

	/**
	 * A path outside of the released folders is refused, however it is spelled.
	 */
	public void testNotReleased() throws IOException {
		for (String path : List.of(
			UNRELEASED,
			"/WEB-INF/data/../conf/sample.xml",
			"/WEB-INF/data/%2e%2e/conf/sample.xml")) {
			assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_NOT_RELEASED__PATH.fill(path), path, content(NEW));
		}
	}

	/**
	 * A deployed application writes nothing, although the file manager finds the file.
	 */
	public void testDeployed() throws IOException {
		System.clearProperty(Environment.OPERATION_MODE);
		assertTrue(Environment.isDeployed());

		assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_DEPLOYED__PATH.fill(RESOURCE), RESOURCE, content(NEW));
	}

	/**
	 * A file the checkout does not contain is not created.
	 */
	public void testNoFile() throws IOException {
		String missing = "/WEB-INF/data/missing.xml";

		assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_NO_FILE__PATH.fill(missing), missing, content(NEW));

		assertFalse(Files.exists(file(missing)));
	}

	/**
	 * Without a binary value, nothing is written.
	 */
	public void testNoBinaryValue() throws IOException {
		assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_NO_CONTENT__PATH.fill(RESOURCE), RESOURCE, null);
		assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_NOT_BINARY__PATH_VALUE.fill(RESOURCE, "some text"),
			RESOURCE, "some text");
	}

	/**
	 * A value whose content cannot be produced completely leaves the file untouched.
	 */
	public void testFailingContent() throws IOException {
		BinaryDataSource failing = new BinaryDataSource() {
			@Override
			public String getName() {
				return "sample.xml";
			}

			@Override
			public long getSize() {
				return -1;
			}

			@Override
			public String getContentType() {
				return "text/xml";
			}

			@Override
			public void deliverTo(OutputStream out) throws IOException {
				out.write("<ne".getBytes(StandardCharsets.UTF_8));
				throw new IOException("Export failed.");
			}
		};

		assertRefused(I18NConstants.ERROR_WRITE_RESOURCE_FAILED__PATH.fill(RESOURCE), RESOURCE, failing);
	}

	/**
	 * No success is reported, if an action following in the chain fails.
	 */
	public void testNoSuccessWhenChainFails() {
		ViewAction failing = (context, input) -> {
			throw new IllegalStateException("Later failure.");
		};
		try {
			run(new WriteResourceAction(RESOURCE), content(NEW), failing);
			fail("The chain fails.");
		} catch (IllegalStateException ex) {
			assertEquals(List.of(), _log);
		}
	}

	/**
	 * No success is reported, if an action following in the chain aborts it.
	 */
	public void testNoSuccessWhenChainAborts() {
		ViewAction aborting = new InterruptibleViewAction() {
			@Override
			public void execute(ReactContext context, Object input, Continuation continuation) {
				continuation.abort();
			}
		};

		run(new WriteResourceAction(RESOURCE), content(NEW), aborting);

		assertEquals(List.of(), _log);
	}

	/**
	 * The action is configured by its tag, but not inside of a transaction, whose commit may still
	 * fail.
	 */
	public void testConfiguration() throws Exception {
		String action = "<write-resource path='" + RESOURCE + "'/>";

		DefaultInstantiationContext valid = new DefaultInstantiationContext(TestWriteResourceAction.class);
		instantiate(valid, action);
		valid.checkErrors();

		DefaultInstantiationContext invalid = new DefaultInstantiationContext(TestWriteResourceAction.class);
		instantiate(invalid, "<with-transaction>" + action + "</with-transaction>");
		assertTrue("The action is refused in a transaction.", invalid.hasErrors());
	}

	private static void instantiate(DefaultInstantiationContext context, String action) throws Exception {
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap("generic-command",
			TypedConfiguration.getConfigurationDescriptor(GenericViewCommand.Config.class)));
		reader.setSource(CharacterContents.newContent("<generic-command>" + action + "</generic-command>"));
		GenericViewCommand.Config config = (GenericViewCommand.Config) reader.read();
		context.checkErrors();
		context.getInstance(config);
	}

	/**
	 * Checks that the action fails with the given message before the actions following it, and that
	 * no file is changed.
	 */
	private void assertRefused(ResKey expected, String path, Object value) throws IOException {
		try {
			run(new WriteResourceAction(path), value, log("next"));
			fail("Writing must be refused: " + path);
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
		}
		assertEquals(List.of(), _log);
		assertEquals(OLD, Files.readString(file(RESOURCE)));
		assertEquals(OLD, Files.readString(file(UNRELEASED)));
	}

	private Path file(String path) {
		return _checkout.resolve(path.substring(1));
	}

	private static BinaryData content(String text) {
		return BinaryDataFactory.createBinaryData(text.getBytes(StandardCharsets.UTF_8));
	}

	private ViewAction log(String entry) {
		return (context, input) -> {
			_log.add(entry);
			return input;
		};
	}

	/** Runs the given actions as chain over the given value, returning the result of the last one. */
	private Object run(ViewAction action, Object value, ViewAction... following) {
		List<ViewAction> actions = new ArrayList<>();
		actions.add(action);
		actions.addAll(List.of(following));
		Object[] result = new Object[1];
		ViewActionChain.run(context(), actions, ActionArguments.of("data", value), done -> result[0] = done);
		return result[0];
	}

	private ReactContext context() {
		return new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")))
				.withErrorSink(new ErrorSink() {
					@Override
					public void showError(HTMLFragment content) {
						_log.add("error");
					}

					@Override
					public void showWarning(HTMLFragment content) {
						_log.add("warning");
					}

					@Override
					public void showInfo(HTMLFragment content) {
						_log.add("info");
					}
				});
	}

	/**
	 * Suite with the {@link LabelProviderService} the message of a refused value is labelled by.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestWriteResourceAction.class,
			ServiceTestSetup.createStarterFactoryForModules(LabelProviderService.Module.INSTANCE,
				TypeIndex.Module.INSTANCE));
	}

}
