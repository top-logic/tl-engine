/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.UploadCommandModel;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * The {@link DropTarget} of a surface carrying upload commands: files dropped on the surface are
 * taken by its declared drops first, then by those of its commands that
 * {@link UploadCommandModel#isDrop() take dropped files}.
 *
 * <p>
 * Each file is taken by one operation: the first that accepts it, the commands being tried in the
 * order of the surface. A command gets its files through
 * {@link UploadCommandModel#upload(ReactContext, List, Runnable)}, so it does with them what it does
 * with files picked by its button. The operations run one after the other, so that the questions they
 * ask the user do not overlap.
 * </p>
 *
 * <p>
 * A command that is not visible offers nothing. One that is disabled refuses the files with its
 * reason, unless another operation takes them.
 * </p>
 *
 * <p>
 * Everything about dragged objects is left to the declared drops.
 * </p>
 */
public final class UploadDropTarget implements DropTarget {

	/** The declared drops of a surface without any. */
	private static final DropTarget NOTHING_DECLARED = new DropTarget() {
		@Override
		public AcceptedKinds acceptedKinds() {
			return AcceptedKinds.NONE;
		}

		@Override
		public void onDrop(DropEvent event) {
			throw DropSupport.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
	};

	/**
	 * A visible command taking dropped files.
	 *
	 * @param state
	 *        The state the command is currently offered in.
	 */
	private record Offered(UploadCommandModel command, ExecutableState state) {

		/**
		 * Why the command takes none of the given number of files, whatever they are; {@code null}
		 * if it may take them.
		 */
		TopLogicException refusal(int count) {
			if (!state.isExecutable()) {
				return CommandErrors.notExecutable(state);
			}
			ResKey refusal = UploadSupport.checkCount(command.isMultiple(), count);
			return refusal == null ? null : new TopLogicException(refusal);
		}

		/**
		 * The reason of {@link #refusal(int)}, {@code null} for none.
		 */
		ResKey reason(int count) {
			if (state.isExecutable()) {
				return UploadSupport.checkCount(command.isMultiple(), count);
			}
			ResKey reason = state.getI18NReasonKey();
			return reason == null || reason == ResKey.NONE ? ExecutableState.NOT_EXEC_DISABLED_REASON : reason;
		}
	}

	/**
	 * The outcome of looking for a command taking files.
	 *
	 * @param command
	 *        The first command accepting the files, {@code null} if none does.
	 * @param refusal
	 *        The reason to show where no operation takes the files, {@code null} if there is no
	 *        visible command.
	 * @param cause
	 *        What {@code refusal} is about, {@code null} if there is none.
	 */
	private record Match(UploadCommandModel command, ResKey refusal, Cause cause) {
		// Pure data.
	}

	/**
	 * What a command refuses files for, in the order the reasons are worth telling the user.
	 */
	private enum Cause {
		/** The command would take files of this type, but is disabled. */
		DISABLED,

		/** The files are not of an accepted type. */
		TYPE,

		/** The command is disabled, and the files are not of an accepted type. */
		DISABLED_TYPE,

		/** The command takes a single file only. */
		COUNT;
	}

	private final ReactContext _context;

	private final DropTarget _declared;

	private final Supplier<? extends Collection<? extends CommandModel>> _commands;

	private final Function<? super UploadCommandModel, ExecutableState> _state;

	/**
	 * Creates an {@link UploadDropTarget}.
	 *
	 * @param context
	 *        The context the commands are run in, and where refused files are reported.
	 * @param declared
	 *        The declared drops of the surface, {@code null} for none.
	 * @param commands
	 *        The commands the surface currently carries, in its order. Those that are no upload
	 *        commands or do not take dropped files are ignored.
	 * @param state
	 *        The state a command is currently offered in on the surface.
	 *
	 * @see #offeredState(UploadCommandModel)
	 */
	public UploadDropTarget(ReactContext context, DropTarget declared,
			Supplier<? extends Collection<? extends CommandModel>> commands,
			Function<? super UploadCommandModel, ExecutableState> state) {
		_context = context;
		_declared = declared == null ? NOTHING_DECLARED : declared;
		_commands = commands;
		_state = state;
	}

	/**
	 * The state a button of the given command is offered in.
	 */
	public static ExecutableState offeredState(UploadCommandModel command) {
		ExecutableState state = command.getExecutableState();
		return state.isExecutable() && !command.isVisible() ? ExecutableState.NOT_EXEC_HIDDEN : state;
	}

	/**
	 * Those of the given commands that take dropped files, in their order.
	 */
	public static List<UploadCommandModel> dropCommands(Collection<? extends CommandModel> commands) {
		List<UploadCommandModel> result = new ArrayList<>();
		for (CommandModel command : commands) {
			if (command instanceof UploadCommandModel upload && upload.isDrop()) {
				result.add(upload);
			}
		}
		return result;
	}

	private List<Offered> offeredCommands() {
		return dropCommands(_commands.get()).stream()
			.map(command -> new Offered(command, _state.apply(command)))
			.filter(offered -> offered.state().isVisible())
			.toList();
	}

	@Override
	public void setOwner(ReactControl owner) {
		_declared.setOwner(owner);
	}

	@Override
	public AcceptedKinds acceptedKinds() {
		return _declared.acceptedKinds();
	}

	@Override
	public Set<DropMode> dropModes() {
		return _declared.dropModes();
	}

	@Override
	public Set<DropMode> dropModes(String kind) {
		return _declared.dropModes(kind);
	}

	@Override
	public DropVerdict check(DropRequest request) {
		return _declared.check(request);
	}

	@Override
	public void onDrop(DropEvent event) {
		_declared.onDrop(event);
	}

	@Override
	public void onDrop(DropEvent event, Runnable onApplied) {
		_declared.onDrop(event, onApplied);
	}

	/**
	 * The declared drops of files, followed by an offer on the surface as a whole for each visible
	 * command.
	 *
	 * <p>
	 * A disabled command is among them: only asked by the client, the surface can show the reason.
	 * </p>
	 */
	@Override
	public List<FileDropOffer> fileDrops() {
		List<FileDropOffer> result = new ArrayList<>(_declared.fileDrops());
		for (Offered offered : offeredCommands()) {
			UploadCommandModel command = offered.command();
			result.add(new FileDropOffer(DropMode.CONTROL, command.getAccept(), command.isMultiple()));
		}
		return result;
	}

	/**
	 * Disabled with the reason of the first command, if there is no declared drop of files and every
	 * visible command is disabled.
	 */
	@Override
	public ExecutableState fileDropState() {
		ExecutableState declared = _declared.fileDropState();
		List<Offered> commands = offeredCommands();
		if (declared.isExecutable() || commands.isEmpty()) {
			return declared;
		}
		return commands.stream().map(Offered::state).filter(ExecutableState::isExecutable).findFirst()
			.orElseGet(() -> ExecutableState.createDisabledState(commands.get(0).reason(1)));
	}

	@Override
	public DropVerdict checkFiles(FileDropRequest request) {
		List<String> types = request.types();
		return combine(_declared.checkFiles(request),
			match(offeredCommands(), types.size(),
				command -> UploadSupport.checkAcceptedTypes(command.getAccept(), types)),
			request::location);
	}

	@Override
	public DropVerdict checkFile(FileDropEvent event, BinaryData file) {
		return combine(_declared.checkFile(event, file), match(offeredCommands(), event, file), event::location);
	}

	/**
	 * The verdict of the declared drops and the commands together.
	 *
	 * <p>
	 * Where both refuse, the reason of a disabled command that would otherwise take the files tells
	 * the user more than that the drops declared for something else do not take them. That an
	 * operation takes a single file only is told where no operation refuses the files for what they
	 * are.
	 * </p>
	 */
	private static DropVerdict combine(DropVerdict declared, Match match, Function<DropMode, DropLocation> locations) {
		if (declared.isAccepted()) {
			return declared;
		}
		if (match.command() != null) {
			return DropVerdict.accepted(locations.apply(DropMode.CONTROL));
		}
		if (match.refusal() == null || (declared.isOffered() && !isTold(match.cause(), declared))) {
			return declared;
		}
		return match.cause() == Cause.COUNT ? DropVerdict.refusedCount(match.refusal())
			: DropVerdict.refused(match.refusal());
	}

	/**
	 * Whether a refusal of the commands with the given cause goes before that of the declared drops.
	 */
	private static boolean isTold(Cause cause, DropVerdict declared) {
		return switch (cause) {
			case DISABLED -> true;
			case TYPE, DISABLED_TYPE -> declared.isCountRefusal();
			case COUNT -> false;
		};
	}

	private static Match match(List<Offered> commands, FileDropEvent event, BinaryData file) {
		return match(commands, event.count(), command -> UploadSupport.checkAccepted(command.getAccept(), file));
	}

	/**
	 * Finds the first of the given commands accepting files.
	 *
	 * @param count
	 *        The number of files dropped together.
	 * @param typeRefusal
	 *        Why the files are not of a type the given command accepts, {@code null} if they are.
	 */
	private static Match match(List<Offered> commands, int count, Function<UploadCommandModel, ResKey> typeRefusal) {
		Match result = new Match(null, null, null);
		for (Offered offered : commands) {
			ResKey refusal = offered.reason(count);
			ResKey type = typeRefusal.apply(offered.command());
			if (refusal == null && type == null) {
				return new Match(offered.command(), null, null);
			}
			Cause cause;
			if (offered.state().isExecutable()) {
				cause = refusal == null ? Cause.TYPE : Cause.COUNT;
			} else {
				cause = type == null ? Cause.DISABLED : Cause.DISABLED_TYPE;
			}
			if (result.cause() == null || cause.compareTo(result.cause()) < 0) {
				result = new Match(null, refusal == null ? type : refusal, cause);
			}
		}
		return result;
	}

	@Override
	public void onFileDrop(FileDropEvent event) {
		onFileDrop(event, () -> {
			// Nothing to follow.
		});
	}

	/**
	 * Distributes the files to the declared drops and the commands, and runs one after the other.
	 *
	 * <p>
	 * A file no operation accepts is reported to the user, the others are processed regardless. Where
	 * no operation can take any file - the commands are disabled, or take a single file only while
	 * several are dropped -, the drop is refused as a whole.
	 * </p>
	 */
	@Override
	public void onFileDrop(FileDropEvent event, Runnable onSettled) {
		List<Offered> commands = offeredCommands();
		boolean declaredApplies = _declared.fileDrops().stream().anyMatch(offer -> event.location(offer.mode()) != null
			&& UploadSupport.checkCount(offer.multiple(), event.count()) == null);
		if (commands.isEmpty()) {
			_declared.onFileDrop(event, onSettled);
			return;
		}
		if (!declaredApplies) {
			checkAnyApplies(commands, event.count());
		}

		List<BinaryData> declaredFiles = new ArrayList<>();
		Map<UploadCommandModel, List<BinaryData>> commandFiles = new LinkedHashMap<>();
		for (Offered offered : commands) {
			commandFiles.put(offered.command(), new ArrayList<>());
		}
		for (BinaryData file : event.files()) {
			DropVerdict declared = _declared.checkFile(event, file);
			Match match = match(commands, event, file);
			if (declared.isAccepted()) {
				declaredFiles.add(file);
			} else if (match.command() != null) {
				commandFiles.get(match.command()).add(file);
			} else {
				UploadSupport.reportFailure(_context.getErrorSink(), file,
					new TopLogicException(combine(declared, match, event::location).reason()));
			}
		}

		Deque<Consumer<Runnable>> uploads = new ArrayDeque<>();
		if (!declaredFiles.isEmpty()) {
			uploads.add(next -> _declared.onFileDrop(event.part(declaredFiles), next));
		}
		commandFiles.forEach((command, files) -> {
			if (!files.isEmpty()) {
				uploads.add(next -> command.upload(_context, files, next));
			}
		});
		if (uploads.size() == 1) {
			// The refusal of the only operation is that of the drop.
			uploads.poll().accept(onSettled);
		} else {
			runNext(uploads, onSettled);
		}
	}

	/**
	 * Refuses the drop as a whole with the first reason, if every command refuses files whatever they
	 * are.
	 */
	private static void checkAnyApplies(List<Offered> commands, int count) {
		TopLogicException first = null;
		for (Offered offered : commands) {
			TopLogicException refusal = offered.refusal(count);
			if (refusal == null) {
				return;
			}
			if (first == null) {
				first = refusal;
			}
		}
		throw first;
	}

	/**
	 * Runs the given uploads, each after the one before is settled.
	 *
	 * <p>
	 * An operation that refuses its files altogether, having changed its state since they were
	 * assigned to it, does not keep the others from running.
	 * </p>
	 */
	private void runNext(Deque<Consumer<Runnable>> uploads, Runnable onSettled) {
		Consumer<Runnable> upload = uploads.poll();
		if (upload == null) {
			onSettled.run();
			return;
		}
		try {
			upload.accept(() -> runNext(uploads, onSettled));
		} catch (RuntimeException ex) {
			CommandErrors.report(_context.getErrorSink(), ex, "Drop of files", UploadDropTarget.class);
			UploadSupport.addFailure(ex);
			runNext(uploads, onSettled);
		}
	}

}
