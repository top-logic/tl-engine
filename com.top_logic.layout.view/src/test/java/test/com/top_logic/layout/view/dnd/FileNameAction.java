/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.dnd;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ArgumentsViewAction;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.util.error.TopLogicException;

/**
 * Configurable test action whose outcome depends on the name of the file it processes: it fails for
 * a file whose name contains {@link #BROKEN}, holds the chain for one whose name contains
 * {@link #HELD}, and resumes it for every other file.
 */
public class FileNameAction extends ArgumentsViewAction {

	/**
	 * Configuration of a {@link FileNameAction}.
	 */
	public interface Config extends PolymorphicConfiguration<FileNameAction>, ConfigPart {

		@Override
		@ClassDefault(FileNameAction.class)
		Class<? extends FileNameAction> getImplementationClass();
	}

	/** Part of the name of a file the action fails for. */
	public static final String BROKEN = "broken";

	/** Part of the name of a file the action holds the chain for. */
	public static final String HELD = "held";

	/** The reason the action fails with. */
	public static final String REASON = "The content is damaged.";

	/** The continuations of the chains held, in the order they came to be held. */
	public static final List<Continuation> CONTINUATIONS = new ArrayList<>();

	/**
	 * Creates a {@link FileNameAction}.
	 */
	@CalledByReflection
	public FileNameAction(InstantiationContext context, Config config) {
		// No configuration.
	}

	@Override
	public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
		String name = ((BinaryData) arguments.value()).getName();
		if (name.contains(BROKEN)) {
			throw new TopLogicException(ResKey.text(REASON));
		}
		if (name.contains(HELD)) {
			CONTINUATIONS.add(continuation);
			return;
		}
		continuation.resume(arguments.value());
	}
}
