/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Environment;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.element.ValueLabel;
import com.top_logic.util.ResourceAccess;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} that writes a binary value to a resource of the web application in the
 * development checkout: the innermost result of the actions it is nested in, or the argument
 * selected with {@code value}.
 *
 * <p>
 * The value must be a binary value ({@link BinaryDataSource}), as {@code instanceExport(...)}
 * produces it from objects of the application. It replaces the content of an existing file. The user
 * is told that the resource was saved, once the rest of the chain has run.
 * </p>
 *
 * <p>
 * The action fails with a message if the resource cannot be written back: its folder is not
 * released for writing (see {@link com.top_logic.util.ResourceAccess.Config#getWritable()}), the
 * application is deployed, or the checkout contains no such file. The TL-Script function
 * {@code webResourceEditable(...)} tells this in advance, so that a command can be offered in the
 * development checkout only.
 * </p>
 *
 * <p>
 * Example: a command saving the contacts of the application as initial data:
 * </p>
 *
 * <pre>
 * &lt;generic-command&gt;
 *   &lt;executability&gt;
 *     &lt;visible-if expr="webResourceEditable('/WEB-INF/data/contacts.objects.xml')"/&gt;
 *   &lt;/executability&gt;
 *   &lt;execute-script function="all(`my.module:Contact`).instanceExport(name: 'contacts.objects.xml')"&gt;
 *     &lt;with-result&gt;
 *       &lt;write-resource path="/WEB-INF/data/contacts.objects.xml"/&gt;
 *     &lt;/with-result&gt;
 *   &lt;/execute-script&gt;
 * &lt;/generic-command&gt;
 * </pre>
 *
 * @see ResourceAccess#isEditable(String)
 */
@InApp
public class WriteResourceAction extends InterruptibleViewAction {

	/**
	 * Configuration for {@link WriteResourceAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<WriteResourceAction>, WithValueArgument {

		/** Tag name of a {@link WriteResourceAction} in an action chain. */
		String TAG_NAME = "write-resource";

		/** Configuration name for {@link #getPath()}. */
		String PATH = "path";

		@Override
		@ClassDefault(WriteResourceAction.class)
		Class<? extends WriteResourceAction> getImplementationClass();

		/**
		 * Path of the resource to write relative to the root of the web application, e.g.
		 * <code>/WEB-INF/data/contacts.objects.xml</code>.
		 */
		@Name(PATH)
		@Mandatory
		String getPath();
	}

	private final String _path;

	/**
	 * Creates a {@link WriteResourceAction} from configuration.
	 */
	@CalledByReflection
	public WriteResourceAction(InstantiationContext context, Config config) {
		this(config.getPath());
	}

	/**
	 * Creates a {@link WriteResourceAction}.
	 *
	 * @param path
	 *        See {@link Config#getPath()}.
	 */
	public WriteResourceAction(String path) {
		_path = path;
	}

	@Override
	public void execute(ReactContext context, Object input, Continuation continuation) {
		if (input == null) {
			throw new TopLogicException(I18NConstants.ERROR_WRITE_RESOURCE_NO_CONTENT__PATH.fill(_path));
		}
		if (!(input instanceof BinaryDataSource content)) {
			throw new TopLogicException(
				I18NConstants.ERROR_WRITE_RESOURCE_NOT_BINARY__PATH_VALUE.fill(_path, ValueLabel.label(input)));
		}
		write(content);

		// Success is reported after the rest of the chain, which may still fail or be aborted.
		AtomicBoolean aborted = new AtomicBoolean();
		continuation.onAbort(() -> aborted.set(true));
		continuation.resume(input);
		if (!aborted.get()) {
			ViewMessages.info(context, I18NConstants.WRITE_RESOURCE_DONE__PATH.fill(_path));
		}
	}

	private void write(BinaryDataSource content) {
		String resource = ResourceAccess.normalize(_path);
		ResourceAccess access = ResourceAccess.getInstance();
		if (!access.isEditable(resource)) {
			throw new TopLogicException(notEditableReason(access, resource));
		}

		try {
			// The content is produced completely before the file is touched, so that a failing export
			// does not leave a truncated file.
			BinaryData data = BinaryDataFactory.createBinaryData(StreamUtilities.readStreamContents(content));
			FileManager.getInstance().createData(resource, data);
		} catch (IOException ex) {
			throw new TopLogicException(I18NConstants.ERROR_WRITE_RESOURCE_FAILED__PATH.fill(_path), ex);
		}
	}

	/**
	 * Why the given resource is not {@link ResourceAccess#isEditable(String) editable}.
	 */
	private ResKey notEditableReason(ResourceAccess access, String resource) {
		if (!access.isWritable(resource)) {
			return I18NConstants.ERROR_WRITE_RESOURCE_NOT_RELEASED__PATH.fill(_path);
		}
		if (Environment.isDeployed()) {
			return I18NConstants.ERROR_WRITE_RESOURCE_DEPLOYED__PATH.fill(_path);
		}
		return I18NConstants.ERROR_WRITE_RESOURCE_NO_FILE__PATH.fill(_path);
	}

	/**
	 * Tells the user that the resource was saved. A file written cannot be rolled back with a
	 * transaction, either.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
