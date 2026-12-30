/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropRequest;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropVerdict;
import com.top_logic.layout.react.control.dnd.FileDropEvent;
import com.top_logic.layout.react.control.dnd.FileDropOffer;
import com.top_logic.layout.react.control.dnd.FileDropRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.DisabledIf;
import com.top_logic.layout.view.command.UploadSequence;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * The {@link DropTarget} of an element's declared drops: it accepts what the drops declare, and
 * applies a drop by running the action chain of the drop that accepts it.
 *
 * <p>
 * The {@link #acceptedKinds() accepted kinds} of the binding are those of its enabled drops
 * together, and reach the client, which thereby offers only a drop that can apply; so do the
 * {@link #dropModes() modes} of the enabled drops, which tell the client how to split an item into
 * zones. A drop that arrives is matched against the declared drops in their declaration order:
 * the first drop that accepts its {@link DropRequest#kind() kind} - a drop accepting
 * {@link AcceptedKinds#ANY any} drag matches every kind and a drag without one, a drop listing
 * kinds matches only a drag of one of them -, finds a {@link DropRequest#location(DropMode)
 * location} for its {@link DropMode mode} at the place the drop was made, and is not restricted
 * there applies it.
 * </p>
 *
 * <p>
 * The binding knows nothing about what the control displays: the control resolves the place a drop
 * is made at into a location per mode - the location of a {@link DropMode#ONTO} drop names the item
 * the drop is made on, that of a {@link DropMode#ORDERED} drop the place among the items. What a
 * declared drop is told about its location is fixed by its {@link DropSignature}: the objects the
 * location refers to, which the refusal function and the action chain receive as named arguments
 * besides the dragged objects and their paths (see {@link DropArguments}), and which are written to
 * the drop's channels before its action chain runs. A drop with an {@link Drop#input() input} adds
 * its value to these arguments.
 * </p>
 *
 * <p>
 * A drop is restricted in three stages, each asked only after the previous one accepted: its
 * {@link Drop#executability() control-wide state} decides whether the drop is offered at all - a
 * disabled drop contributes no kind and no mode, and applies nothing; its
 * {@link Drop#targetRule() target rule} decides over the item an {@link DropMode#ONTO} drop is made
 * on; its {@link Drop#refuseIf() refusal function} decides over the dragged objects and the objects
 * the location refers to together. A drop that refuses passes the drop on to the next declared one; where none accepts,
 * the first refusal is what the user is shown, see {@link #check(DropRequest)}.
 * </p>
 *
 * <p>
 * Files dragged from outside the browser are taken by the {@link FileDrop}s only, and dragged objects
 * by the {@link Drop}s only, see {@link #onFileDrop(FileDropEvent)}.
 * </p>
 *
 * @see DropConfig
 * @see FileDropConfig
 * @see DeclaredDrop
 */
public class DropBinding implements DropTarget {

	/**
	 * One declared drop.
	 *
	 * @param accepted
	 *        The kinds of the drags the drop accepts.
	 * @param signature
	 *        The mode of the drop - made on the control as a whole, onto a single item, or at a
	 *        place in the order of the items - and the objects it refers to at its location.
	 * @param channels
	 *        The channel each {@link DropSignature#references() reference} of the signature is
	 *        written to before the actions run; a reference without an entry is written nowhere.
	 * @param actions
	 *        The action chain applying the drop, run with the {@link DropArguments arguments} of the
	 *        drop.
	 * @param executability
	 *        The control-wide state of the drop, asked anew on every use: while it is not
	 *        executable, the drop is neither announced nor applied.
	 * @param targetRule
	 *        The rule deciding over the item a {@link DropMode#ONTO} drop is made on, the item being
	 *        its input. Not asked for a drop of another mode.
	 * @param refuseIf
	 *        Computes the reason a drop is refused from the {@link DropArguments arguments} of the
	 *        drop, the ones its actions run with; the result is interpreted as by
	 *        {@link DisabledIf#reasonState(Object)}. {@code null} refuses nothing.
	 * @param names
	 *        The names of the {@link DropArguments arguments} of the drop, see
	 *        {@link DropArguments#names(DropOperationConfig, DropSignature)}.
	 * @param input
	 *        The current value of the {@link DropOperationConfig#getInput() input} of the drop, asked anew on
	 *        every use; the refusal function and the action chain see it as the last of the objects
	 *        the drop refers to, after those of the signature. {@code null} for a drop without
	 *        input.
	 */
	public record Drop(AcceptedKinds accepted, DropSignature signature, Map<DropReference, ViewChannel> channels,
			List<ViewAction> actions, Supplier<ExecutableState> executability, ViewExecutabilityRule targetRule,
			Function<ActionArguments, Object> refuseIf, List<String> names, Supplier<?> input)
			implements DropOperation<List<DraggedObject>> {

		/**
		 * Creates a {@link Drop} without input.
		 */
		public Drop(AcceptedKinds accepted, DropSignature signature, Map<DropReference, ViewChannel> channels,
				List<ViewAction> actions, Supplier<ExecutableState> executability, ViewExecutabilityRule targetRule,
				Function<ActionArguments, Object> refuseIf, List<String> names) {
			this(accepted, signature, channels, actions, executability, targetRule, refuseIf, names, null);
		}

		/**
		 * Creates a {@link Drop} whose arguments have their default names.
		 *
		 * @see DropArguments#defaultNames(DropSignature)
		 */
		public Drop(AcceptedKinds accepted, DropSignature signature, Map<DropReference, ViewChannel> channels,
				List<ViewAction> actions, Supplier<ExecutableState> executability, ViewExecutabilityRule targetRule,
				Function<ActionArguments, Object> refuseIf) {
			this(accepted, signature, channels, actions, executability, targetRule, refuseIf,
				DropArguments.defaultNames(signature));
		}

		/**
		 * Creates an unrestricted {@link Drop}: always enabled, accepting every target.
		 *
		 * @see #Drop(AcceptedKinds, DropSignature, Map, List, Supplier, ViewExecutabilityRule,
		 *      Function)
		 */
		public Drop(AcceptedKinds accepted, DropSignature signature, Map<DropReference, ViewChannel> channels,
				List<ViewAction> actions) {
			this(accepted, signature, channels, actions, () -> ExecutableState.EXECUTABLE,
				ViewExecutabilityRule.ALWAYS_EXECUTABLE, null);
		}

		@Override
		public Object mainArgument(List<DraggedObject> dropped) {
			return DraggedObject.objects(dropped);
		}

		@Override
		public List<DraggedObject> items(List<DraggedObject> dropped) {
			return dropped;
		}
	}

	/**
	 * One declared drop of files dragged from outside the browser.
	 *
	 * @param accept
	 *        The accepted file types, see {@link UploadSupport#checkAccepted(String, BinaryData)}.
	 * @param multiple
	 *        Whether the drop takes several files dropped at once.
	 * @param signature
	 *        See {@link DropOperation#signature()}.
	 * @param channels
	 *        See {@link DropOperation#channels()}.
	 * @param actions
	 *        The action chain applying the drop, run once for each file.
	 * @param executability
	 *        See {@link DropOperation#executability()}. While it is not executable, the drop is as if
	 *        it were not declared.
	 * @param targetRule
	 *        See {@link DropOperation#targetRule()}.
	 * @param refuseIf
	 *        See {@link DropOperation#refuseIf()}. The file is {@code null} while it is dragged.
	 * @param names
	 *        See {@link DropOperation#names()}.
	 * @param input
	 *        See {@link DropOperation#input()}.
	 */
	public record FileDrop(String accept, boolean multiple, DropSignature signature,
			Map<DropReference, ViewChannel> channels, List<ViewAction> actions,
			Supplier<ExecutableState> executability, ViewExecutabilityRule targetRule,
			Function<ActionArguments, Object> refuseIf, List<String> names, Supplier<?> input)
			implements DropOperation<BinaryData> {

		@Override
		public Object mainArgument(BinaryData file) {
			return file;
		}

		@Override
		public List<DraggedObject> items(BinaryData file) {
			return file == null ? List.of() : List.of(DraggedObject.withoutTree(file));
		}

		@Override
		public ResKey genericRefusal() {
			return I18NConstants.ERROR_FILE_REFUSED;
		}

		/**
		 * Why this drop refuses a file dropped at the given location, {@code null} if it accepts it.
		 *
		 * @param typeRefusal
		 *        Why the file is not of an {@link #accept() accepted type}, {@code null} if it is.
		 * @param file
		 *        The file, {@code null} while it is dragged.
		 */
		ResKey refusal(DropLocation location, Supplier<ResKey> typeRefusal, BinaryData file) {
			ResKey refusal = targetRefusal(location);
			if (refusal == null) {
				refusal = typeRefusal.get();
			}
			return refusal != null ? refusal : contentRefusal(location, file);
		}
	}

	/**
	 * The outcome of matching a drop against the declared drops.
	 *
	 * @param drop
	 *        The declared drop that accepts the drop, {@code null} if none does.
	 * @param location
	 *        The location {@code drop} accepts the drop at, {@code null} if none does.
	 * @param refusal
	 *        The first refusal met on the way, {@code null} if there was none.
	 * @param countRefusal
	 *        Whether {@code refusal} is about the number of files only.
	 */
	private record Match<D extends DropOperation<?>>(D drop, DropLocation location, ResKey refusal,
			boolean countRefusal) {

		/** A match without a refusal about the number of files. */
		Match(D drop, DropLocation location, ResKey refusal) {
			this(drop, location, refusal, false);
		}
	}

	private final ReactContext _context;

	private final List<Drop> _drops;

	private final List<FileDrop> _fileDrops;

	/** The control the drops are made on, {@code null} if it is not known. */
	private ReactControl _owner;

	/**
	 * Creates a {@link DropBinding} taking no files.
	 *
	 * @see #DropBinding(ReactContext, List, List)
	 */
	public DropBinding(ReactContext context, List<Drop> drops) {
		this(context, drops, List.of());
	}

	/**
	 * Creates a {@link DropBinding}.
	 *
	 * @param context
	 *        The context the action chains run in.
	 * @param drops
	 *        The declared drops, in declaration order - which is the order a drop is matched
	 *        against them in.
	 * @param fileDrops
	 *        The declared drops of files, in declaration order.
	 */
	public DropBinding(ReactContext context, List<Drop> drops, List<FileDrop> fileDrops) {
		_context = context;
		_drops = drops;
		_fileDrops = fileDrops;
	}

	@Override
	public void setOwner(ReactControl owner) {
		_owner = owner;
	}

	/** Whether the control the drops are made on is gone. */
	private boolean isOwnerGone() {
		return _owner != null && _owner.isDisposed();
	}

	/**
	 * The kinds accepted by any of the declared drops that are currently {@link Drop#isEnabled()
	 * enabled}.
	 */
	@Override
	public AcceptedKinds acceptedKinds() {
		AcceptedKinds result = AcceptedKinds.NONE;
		for (Drop drop : _drops) {
			if (drop.isEnabled()) {
				result = result.union(drop.accepted());
			}
		}
		return result;
	}

	/**
	 * The modes of the declared drops that are currently {@link Drop#isEnabled() enabled}, in
	 * declaration order.
	 */
	@Override
	public Set<DropMode> dropModes() {
		Set<DropMode> result = new LinkedHashSet<>();
		for (Drop drop : _drops) {
			if (drop.isEnabled()) {
				result.add(drop.mode());
			}
		}
		return result;
	}

	/**
	 * The modes of the declared drops that are currently {@link Drop#isEnabled() enabled} and accept
	 * a drag of the given kind, in declaration order.
	 */
	@Override
	public Set<DropMode> dropModes(String kind) {
		Set<DropMode> result = new LinkedHashSet<>();
		for (Drop drop : _drops) {
			if (drop.isEnabled() && drop.accepted().accepts(kind)) {
				result.add(drop.mode());
			}
		}
		return result;
	}

	/**
	 * Decides which declared drop applies the given drop, and where.
	 *
	 * <p>
	 * The declared drops are tried in declaration order. A drop not accepting the drag's kind, or
	 * finding no location for its mode in the request, is skipped silently; one that is
	 * {@link Drop#isEnabled() disabled}, or whose {@link Drop#targetRule() target rule} or
	 * {@link Drop#refuseIf() refusal function} refuses the drop at its location, is skipped with its
	 * reason. The first drop that accepts wins, and the verdict accepts the drop at its location.
	 * Where none accepts, the verdict is the first refusal met, or a refusal as not accepted where
	 * there was none. Nothing is modified, in particular no channel of a reference is written.
	 * </p>
	 */
	@Override
	public DropVerdict check(DropRequest request) {
		Match<Drop> match = match(request);
		if (match.drop() != null) {
			return DropVerdict.accepted(match.location());
		}
		return DropVerdict.refused(match.refusal() != null ? match.refusal()
			: com.top_logic.layout.react.I18NConstants.ERROR_DROP_NOT_ACCEPTED);
	}

	/**
	 * Applies the drop through the declared drop that accepts it at its location.
	 *
	 * <p>
	 * The drop is matched as {@link #check(DropRequest)} matches a {@link DropRequest#of(DropEvent)
	 * request of exactly the event's location} - which picks the same declared drop the check of the
	 * place it was made at picked: a drop declared before it either has no location of the event's
	 * mode, or refused that same location. A drop nothing accepts does nothing.
	 * </p>
	 *
	 * <p>
	 * Where a form with unsaved input depends on a channel of a reference, a
	 * {@link ChannelVetoException} asks the user before anything of the drop happens. Once the input
	 * is saved or discarded, the drop is checked again and applied as a whole. A drop refused by then,
	 * or whose dragged object or target is deleted by then, is answered with the reason; one on a
	 * control that is gone by then does nothing.
	 * </p>
	 */
	@Override
	public void onDrop(DropEvent event) {
		onDrop(event, null);
	}

	/**
	 * Applies the drop as {@link #onDrop(DropEvent)} does, and runs the given follow-up once the
	 * action chain of the matching drop has run to its end.
	 *
	 * <p>
	 * The follow-up runs as a last step of the chain: after an action that waits for the user, it
	 * runs once the chain resumes, and an aborted chain does not run it - neither does a drop
	 * nothing accepts.
	 * </p>
	 */
	@Override
	public void onDrop(DropEvent event, Runnable onApplied) {
		Match<Drop> match = match(DropRequest.of(event));
		if (match.drop() != null) {
			try {
				match.drop().publish(match.location());
			} catch (ChannelVetoException veto) {
				InvolvedObjects objects = new InvolvedObjects(event.items(), match.location());
				throw veto.withContinuation(() -> retry(event, objects, onApplied));
			}
			apply(match.drop(), event.items(), match.location(), onApplied);
		}
	}

	/** Applies a drop the user was asked about, if it is still possible. */
	private void retry(DropEvent event, InvolvedObjects objects, Runnable onApplied) {
		if (isOwnerGone()) {
			return;
		}
		ResKey refusal = objects.deletedRefusal();
		if (refusal == null) {
			refusal = DropSupport.dragRefusal(event.source(), event.items());
		}
		if (refusal == null) {
			refusal = check(DropRequest.of(event)).reason();
		}
		if (refusal != null) {
			throw DropSupport.refused(refusal);
		}
		onDrop(event, onApplied);
	}

	/**
	 * Matches the given drop against the declared drops in declaration order, see
	 * {@link #check(DropRequest)}.
	 */
	private Match<Drop> match(DropRequest request) {
		ResKey firstRefusal = null;
		for (Drop drop : _drops) {
			if (!drop.accepted().accepts(request.kind())) {
				continue;
			}
			DropLocation location = request.location(drop.mode());
			if (location == null) {
				continue;
			}
			ResKey refusal;
			if (!drop.isEnabled()) {
				refusal = drop.reasonOf(drop.executability().get());
				if (refusal == null) {
					// The drop turned enabled between the two lookups; it is refused all the same.
					refusal = I18NConstants.ERROR_DROP_REFUSED;
				}
			} else {
				refusal = drop.targetRefusal(location);
				if (refusal == null) {
					refusal = drop.contentRefusal(location, request.items());
				}
			}
			if (refusal == null) {
				return new Match<>(drop, location, null);
			}
			if (firstRefusal == null) {
				firstRefusal = refusal;
			}
		}
		return new Match<>(null, null, firstRefusal);
	}

	private void apply(Drop drop, List<DraggedObject> dragged, DropLocation location, Runnable onApplied) {
		List<ViewAction> actions = drop.actions();
		if (onApplied != null) {
			actions = new ArrayList<>(actions);
			actions.add((context, input) -> {
				onApplied.run();
				return input;
			});
		}
		ViewActionChain.run(_context, actions, drop.arguments(dragged, location), null);
	}

	/**
	 * The declared drops of files that are currently {@link DropOperation#isEnabled() enabled}, in
	 * declaration order.
	 */
	@Override
	public List<FileDropOffer> fileDrops() {
		return _fileDrops.stream()
			.filter(DropOperation::isEnabled)
			.map(drop -> new FileDropOffer(drop.mode(), drop.accept(), drop.multiple()))
			.toList();
	}

	/**
	 * Decides whether a declared drop of files may take the dragged files, and where.
	 *
	 * <p>
	 * The drops are tried as for dropped files, see {@link #onFileDrop(FileDropEvent)}, with the
	 * refusal function getting {@code null} for the file, and the accepted types refusing the files
	 * only if none of them can be of an accepted type, see
	 * {@link UploadSupport#checkAcceptedTypes(String, java.util.Collection)}.
	 * </p>
	 */
	@Override
	public DropVerdict checkFiles(FileDropRequest request) {
		List<String> types = request.types();
		Match<FileDrop> match = matchFile(request.locations(), types.size(), (drop, location) -> drop.refusal(location,
			() -> UploadSupport.checkAcceptedTypes(drop.accept(), types), null));
		return verdict(match);
	}

	@Override
	public DropVerdict checkFile(FileDropEvent event, BinaryData file) {
		return verdict(match(event, file));
	}

	private static DropVerdict verdict(Match<FileDrop> match) {
		if (match.drop() != null) {
			return DropVerdict.accepted(match.location());
		}
		if (match.countRefusal()) {
			return DropVerdict.refusedCount(match.refusal());
		}
		return match.refusal() != null ? DropVerdict.refused(match.refusal())
			: DropVerdict.notOffered(com.top_logic.layout.react.I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
	}

	private Match<FileDrop> match(FileDropEvent event, BinaryData file) {
		return matchFile(event::location, event.count(), (drop, location) -> drop.refusal(location,
			() -> UploadSupport.checkAccepted(drop.accept(), file), file));
	}

	/**
	 * Applies the drop one file after the other, each through the first declared drop of files that
	 * accepts it.
	 *
	 * <p>
	 * A drop that is {@link DropOperation#isEnabled() disabled}, or finds no location for its mode, is
	 * skipped silently. Of the others, the first one accepting the file takes it; where none does, the
	 * first refusal is reported for the file, that of a drop taking a single file only after those
	 * about the file itself. The decision on a file is made when its turn comes, so
	 * it sees what the files before it changed. The channels of the references are written before the
	 * action chain runs for a file.
	 * </p>
	 *
	 * <p>
	 * Several files dropped where only drops for a single file apply are refused with one message.
	 * </p>
	 *
	 * <p>
	 * Where a form with unsaved input depends on a channel of a reference, the user is asked before
	 * the file is processed. The files are kept until the answer: once the input is saved or
	 * discarded, the decision on the file is made anew and the drop goes on; if the user cancels, the
	 * file and those after it are given up. If the target is deleted or the control gone by then, each
	 * of them is reported.
	 * </p>
	 *
	 * @see UploadSequence
	 */
	@Override
	public void onFileDrop(FileDropEvent event) {
		onFileDrop(event, () -> {
			// Nothing to follow.
		});
	}

	@Override
	public void onFileDrop(FileDropEvent event, Runnable onSettled) {
		List<FileDrop> candidates = _fileDrops.stream()
			.filter(drop -> drop.isEnabled() && event.location(drop.mode()) != null)
			.toList();
		if (candidates.isEmpty()) {
			throw DropSupport.refused(com.top_logic.layout.react.I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
		}
		ResKey countRefusal =
			UploadSupport.checkCount(candidates.stream().anyMatch(FileDrop::multiple), event.count());
		if (countRefusal != null) {
			throw new TopLogicException(countRefusal);
		}
		AtomicReference<InvolvedObjects> asked = new AtomicReference<>();
		UploadSequence.run(_context, event.files(), file -> processing(event, file, asked),
			() -> isOwnerGone() ? com.top_logic.layout.view.command.I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED
				: asked.get().deletedRefusal(),
			onSettled);
	}

	/**
	 * How the given file is processed.
	 *
	 * @param asked
	 *        Receives the objects of the drop, if the user has to be asked before it is made.
	 * @throws TopLogicException
	 *         If no declared drop accepts the file.
	 */
	private UploadSequence.Processing processing(FileDropEvent event, BinaryData file,
			AtomicReference<InvolvedObjects> asked) {
		Match<FileDrop> match = match(event, file);
		FileDrop drop = match.drop();
		if (drop == null) {
			throw new TopLogicException(match.refusal() != null ? match.refusal()
				: com.top_logic.layout.react.I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
		}
		try {
			drop.publish(match.location());
		} catch (ChannelVetoException veto) {
			asked.set(new InvolvedObjects(List.of(), match.location()));
			throw veto;
		}
		return new UploadSequence.Processing(drop.actions(), drop.arguments(file, match.location()), null);
	}

	/**
	 * Matches a file against the declared drops of files in declaration order.
	 *
	 * @param count
	 *        The number of files dropped together.
	 * @param refusal
	 *        Why the given drop refuses the file at the given location, whatever the number of files,
	 *        {@code null} if it accepts it.
	 * @return The match, without a drop and a refusal if no enabled drop has a location.
	 */
	private Match<FileDrop> matchFile(Function<DropMode, DropLocation> locations, int count,
			BiFunction<FileDrop, DropLocation, ResKey> refusal) {
		ResKey firstRefusal = null;
		ResKey countRefusal = null;
		for (FileDrop drop : _fileDrops) {
			DropLocation location = drop.isEnabled() ? locations.apply(drop.mode()) : null;
			if (location == null) {
				continue;
			}
			ResKey tooMany = UploadSupport.checkCount(drop.multiple(), count);
			if (tooMany != null) {
				countRefusal = tooMany;
				continue;
			}
			ResKey reason = refusal.apply(drop, location);
			if (reason == null) {
				return new Match<>(drop, location, null);
			}
			if (firstRefusal == null) {
				firstRefusal = reason;
			}
		}
		return firstRefusal != null ? new Match<>(null, null, firstRefusal)
			: new Match<>(null, null, countRefusal, countRefusal != null);
	}

}
