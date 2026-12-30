/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.lang.invoke.MethodHandles.Lookup;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Function;

import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link ViewCommand} rendered as a toolbar button that, on click, opens a native file picker and
 * uploads the selected file(s) directly - without an intermediate dialog.
 *
 * <p>
 * Every other trigger of the command - an entry of a menu, a tile, the activation of a row - opens the
 * file chooser as well, see {@link FileRequest}. A value supplied by the trigger, the row, is an
 * argument of the actions and the rules beside the file, under the name the trigger gives it.
 * </p>
 *
 * <p>
 * The configured action chain (e.g. {@code <confirm>} + {@code <with-transaction><execute-script>})
 * runs <em>once per uploaded file</em>, sequentially, with the uploaded file (a
 * {@link com.top_logic.basic.io.binary.BinaryData}) as the chain's main argument, named by
 * {@link Config#getAs()}. Container/context values are threaded into the actions via their
 * {@code <inputs>} channel references, exactly as for
 * a {@code <generic-command>}.
 * </p>
 *
 * <p>
 * The configured {@link Config#getExecutability() executability} and {@link Config#getAccess()
 * access} rules decide whether files may be uploaded at all: they see the {@link Config#getInputs()
 * inputs} and the value of the trigger only, that value or the first input being their default
 * argument (see {@link Config#ruleScope(ActionScope)}). The rules the actions bring of their own decide over the
 * arguments of a run, the uploaded file included.
 * </p>
 *
 * <p>
 * {@link #execute(ReactContext, ActionArguments) Executing} the command asks the user for the files.
 * Its button uploads them on its own, see {@link ViewUploadCommandModel}.
 * </p>
 */
@InApp
public class UploadCommand implements ViewCommand {

	/**
	 * Configuration for {@link UploadCommand}.
	 */
	@TagName("upload-command")
	public interface Config extends ViewCommand.Config {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		@Override
		@ClassDefault(UploadCommand.class)
		Class<? extends ViewCommand> getImplementationClass();

		/** Configuration name for {@link #getAs()}. */
		String AS = "as";

		/** Configuration name for {@link #isDrop()}. */
		String DROP = "drop";

		/**
		 * The chain of actions to execute once per uploaded file.
		 *
		 * <p>
		 * The actions run with the uploaded file as main argument named by {@link #getAs() as},
		 * together with the values of the {@link #getInputs() inputs}.
		 * </p>
		 */
		@DefaultContainer
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewAction>> getActions();

		/**
		 * The file types the command accepts, as comma separated list (e.g. {@code "image/*,.pdf"}).
		 *
		 * <p>
		 * An entry is a MIME type ({@code application/pdf}), a MIME pattern ({@code image/*}) or a
		 * file extension ({@code .pdf}). Defaults to {@code "*"} (no restriction).
		 * </p>
		 *
		 * <p>
		 * The file chooser offers files of these types. An uploaded file of another type is refused
		 * with a message before the actions run for it, the other files are processed. The name of
		 * the file or the content type declared by the browser must match one of the entries; the
		 * content of the file is not inspected.
		 * </p>
		 */
		@Name("accept")
		@StringDefault("*")
		String getAccept();

		/**
		 * Whether multiple files may be uploaded at once.
		 *
		 * <p>
		 * If not, an upload of several files is refused as a whole.
		 * </p>
		 */
		@Name("multiple")
		@BooleanDefault(true)
		boolean isMultiple();

		/**
		 * Whether files can also be dropped on the surface carrying the command, dragged from
		 * outside the browser.
		 *
		 * <p>
		 * The surface is what the command is a command of: the {@code <panel>}, the {@code <window>}
		 * or the {@code <data-list>}, on which files can be dropped anywhere, also on its header
		 * and where it is empty. A command its content contributes belongs to it as well. Without such
		 * a surface - as the action of a {@code <button>} - the button of the command itself takes the
		 * files. As an entry of a menu, the command uploads the files picked after choosing the entry;
		 * the menu itself is no surface to drop files on.
		 * </p>
		 *
		 * <p>
		 * Dropped files are processed exactly like files picked with the button: the same actions
		 * for each file, the same {@link #getAccept() accepted types}, and the same
		 * {@link #getExecutability() executability}. While the command is disabled, files dragged over
		 * the surface are refused with the reason; while it is hidden, it does not take files.
		 * </p>
		 *
		 * <p>
		 * Where the surface has several such commands, the first one accepting a file gets it, so
		 * commands of different {@link #getAccept() types} share the files of one drop. A
		 * {@code <file-drop>} declared by the same element comes before the commands. An element
		 * within the surface that takes the files at the pointer, or refuses them with a reason,
		 * comes before the surface.
		 * </p>
		 */
		@Name(DROP)
		boolean isDrop();

		/**
		 * The name of the argument holding the uploaded file.
		 */
		@Name(AS)
		@StringDefault(FILE_ARGUMENT)
		String getAs();

		/**
		 * The uploaded file.
		 */
		@Override
		default List<String> parameterNames() {
			return List.of(getAs());
		}

		@Override
		default String mainParameter() {
			return getAs();
		}

		/**
		 * The configured rules decide over the {@link #getInputs() inputs} and the value of the
		 * trigger alone: they decide whether files may be uploaded at all, before any file exists.
		 * Their default argument is the value of the trigger, the first input without one. Further
		 * values the trigger supplies are arguments as well.
		 */
		@Override
		default ActionScope ruleScope(ActionScope trigger) {
			CommandArguments arguments = new CommandArguments(getInputs(), trigger, List.of(), null);
			return arguments.getTrigger() == null ? arguments.inputScope() : arguments.scope();
		}
	}

	/**
	 * Name of the argument holding the uploaded file when no other {@link Config#getAs() name} is
	 * given.
	 */
	public static final String FILE_ARGUMENT = "file";

	private final CommandArguments _arguments;

	private final List<ViewAction> _actions;

	private final String _accept;

	private final boolean _multiple;

	private final boolean _drop;

	private final ResKey _label;

	private final ButtonTone _tone;

	/**
	 * Creates a new {@link UploadCommand} from configuration.
	 */
	@CalledByReflection
	public UploadCommand(InstantiationContext context, Config config) {
		_arguments = CommandArguments.of(config, ActionScope.of(context));
		_actions = ViewActions.instantiate(context, config.getActions(), _arguments.scope());
		_accept = config.getAccept();
		_multiple = config.isMultiple();
		_drop = config.isDrop();
		_label = config.getLabel();
		_tone = CommandCliques.tone(config);
	}

	/**
	 * The {@link Config#getLabel() label} this command is configured with, {@code null} for a
	 * command without a label.
	 */
	@Override
	public ResKey getLabel() {
		return _label;
	}

	/**
	 * The arguments the actions run with, the uploaded file being the main argument.
	 */
	public CommandArguments getArguments() {
		return _arguments;
	}

	/**
	 * The action chain run once per uploaded file.
	 */
	public List<ViewAction> getActions() {
		return _actions;
	}

	/**
	 * The tone the {@link #getActions() chain} runs in, the tone this command takes from its
	 * configuration (see {@link CommandCliques#tone(ViewCommand.Config)}).
	 *
	 * @return {@code null} when the tone follows what the actions of the chain do.
	 */
	public ButtonTone getChainTone() {
		return _tone;
	}

	/**
	 * The rules the actions run per uploaded file {@link ViewAction#getIntrinsicRule() bring of
	 * their own}, combined.
	 */
	@Override
	public ViewExecutabilityRule getIntrinsicRule() {
		return ViewActions.intrinsicRule(_actions);
	}

	/**
	 * The {@link Config#getAccept() file types} this command accepts.
	 */
	public String getAccept() {
		return _accept;
	}

	/**
	 * Whether multiple files may be {@link Config#isMultiple() uploaded at once}.
	 */
	public boolean isMultiple() {
		return _multiple;
	}

	/**
	 * Whether files can also be {@link Config#isDrop() dropped on the surface} carrying the command.
	 */
	public boolean isDrop() {
		return _drop;
	}

	@Override
	public void execute(ReactContext context, Object input) {
		execute(context, _arguments.arguments(context, input));
	}

	/**
	 * Asks the user for the files, and runs the actions for each file picked.
	 *
	 * @param arguments
	 *        The arguments the actions run with, in addition to the file.
	 */
	@Override
	public void execute(ReactContext context, ActionArguments arguments) {
		ActionArguments given = arguments == null ? ActionArguments.NONE : arguments;
		FileRequest.open(context, FileChooserDisplay.of(getAccept(), isMultiple()),
			(files, onSettled) -> processFiles(context, files, file -> given.with(_arguments.mainName(), file),
				onSettled));
	}

	/**
	 * Runs the actions for each of the given files, one after the other, and reports each file that is
	 * not of an {@link #getAccept() accepted type}.
	 *
	 * @param context
	 *        The context the actions run in, and where failures are reported.
	 * @param files
	 *        The uploaded files.
	 * @param arguments
	 *        The arguments for a file, asked when its turn comes.
	 * @param onSettled
	 *        Runs after the last file has settled.
	 * @throws TopLogicException
	 *         If several files are given to a command that does not accept {@link #isMultiple()
	 *         multiple} files; none of them is processed then.
	 */
	void processFiles(ReactContext context, List<BinaryData> files, Function<BinaryData, ActionArguments> arguments,
			Runnable onSettled) {
		ResKey countRefusal = UploadSupport.checkCount(isMultiple(), files.size());
		if (countRefusal != null) {
			throw new TopLogicException(countRefusal);
		}
		UploadSequence.run(context, files, file -> {
			ResKey refusal = UploadSupport.checkAccepted(getAccept(), file);
			if (refusal != null) {
				throw new TopLogicException(refusal);
			}
			return new UploadSequence.Processing(getActions(), arguments.apply(file), getChainTone());
		}, onSettled);
	}
}
