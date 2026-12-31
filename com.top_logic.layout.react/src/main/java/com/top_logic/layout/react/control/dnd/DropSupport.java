/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import jakarta.servlet.http.Part;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadParts;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The part of the drop protocol every control accepting drops shares: the wire names, resolving
 * the dragged objects from the source control, and answering drop probes.
 *
 * <p>
 * A control accepting drops creates one {@link DropSupport} and keeps to itself only what its
 * drop targets are: which client-side key designates which target, and what a drop on it does.
 * A control whose items are places of a drop - rows of a table, nodes of a tree - hands its
 * {@link DropTarget} to {@link #setTarget(DropTarget)} and resolves the item and zone a drop names
 * into a {@link DropPlace}; applying and probing a drop is then
 * {@link #drop(DropArguments, DropPlace.Resolver)} and
 * {@link #probe(DropProbeArguments, DropPlace.Resolver)}.
 * </p>
 *
 * <p>
 * Files dragged from outside the browser take the same way: they are dropped by an upload to the
 * control, which hands it to {@link #upload(Collection, DropPlace.Resolver)}, and probed by
 * {@link #probeFiles(FileDropProbeArguments, DropPlace.Resolver)}.
 * </p>
 *
 * <p>
 * A drop is recorded and replayed as it is dispatched: the ids it names are
 * {@link com.top_logic.layout.react.control.identity.DisplayedObjectId}s, see {@link DropArguments}.
 * </p>
 */
public final class DropSupport {

	/** State key telling the client whether the control's items may be dragged. */
	public static final String DRAG_ENABLED = "dragEnabled";

	/**
	 * State key holding the {@link DragSourceControl#dragKind() kind} of a drag payload, absent for a
	 * drag without a kind.
	 */
	public static final String DRAG_KIND = "dragKind";

	/**
	 * State key telling the client whether a drop is accepted of {@link AcceptedKinds#any() any}
	 * drag, with any kind or none.
	 */
	public static final String DROP_ACCEPTS_ANY = "dropAcceptsAny";

	/**
	 * State key holding the {@link AcceptedKinds#kinds() kinds} a drop is accepted of, where
	 * {@link #DROP_ACCEPTS_ANY} is not set.
	 */
	public static final String DROP_ACCEPTS = "dropAccepts";

	/**
	 * State key holding the {@link DropMode#wireName() wire names} of the
	 * {@link DropTarget#dropModes() modes} of the operations a drop is accepted by, in the target's
	 * order.
	 *
	 * <p>
	 * The client splits an item into the {@link DropZone zones} these modes need.
	 * </p>
	 */
	public static final String DROP_MODES = "dropModes";

	/**
	 * State key: for each of the listed {@link #DROP_ACCEPTS accepted kinds}, the
	 * {@link DropTarget#dropModes(String) modes} of the operations accepting a drag of that kind, by
	 * kind.
	 *
	 * <p>
	 * The client splits an item by the modes of the kind it drags; a drag of a kind not listed here
	 * is split by the {@link #DROP_MODES modes of the whole target}.
	 * </p>
	 */
	public static final String DROP_MODES_BY_KIND = "dropModesByKind";

	/**
	 * State key holding the verdicts answered to the {@link #CMD_DROP_PROBE probes} of the running
	 * drag, by {@link ProbeArguments#getProbe() probe identifier}.
	 *
	 * <p>
	 * Each entry holds {@link #VERDICT_ACCEPTED} and, for a refusal, {@link #VERDICT_REASON}; an
	 * acceptance may name the {@link #VERDICT_MARKER marker} to draw and the
	 * {@link #VERDICT_MARKER_KEY item} to draw it at. The
	 * verdicts of a drag accumulate, so a client receiving several answers at once misses none of
	 * them; a probe of the next drag discards them.
	 * </p>
	 */
	public static final String DROP_VERDICTS = "dropVerdicts";

	/** Entry of a {@link #DROP_VERDICTS} verdict telling whether the drop is accepted. */
	public static final String VERDICT_ACCEPTED = "accepted";

	/**
	 * Entry of a refusing {@link #DROP_VERDICTS} verdict holding the reason, in the user's language.
	 */
	public static final String VERDICT_REASON = "reason";

	/**
	 * Entry of an accepting {@link #DROP_VERDICTS} verdict holding the {@link DropMarker#wireName()
	 * wire name} of the marker the client draws for the location the drop is accepted at.
	 */
	public static final String VERDICT_MARKER = "marker";

	/**
	 * Entry of an accepting {@link #DROP_VERDICTS} verdict holding the client-side key of the item
	 * the {@link #VERDICT_MARKER marker} is drawn at, absent for a marker of the control as a whole.
	 */
	public static final String VERDICT_MARKER_KEY = "markerKey";

	/**
	 * State key holding the operations the control currently offers for files dragged from outside
	 * the browser, in the order they are tried; empty for a control accepting no files.
	 *
	 * <p>
	 * Each entry holds the {@link #FILE_DROP_MODE}, the {@link #FILE_DROP_ACCEPT} and the
	 * {@link #FILE_DROP_MULTIPLE} of the operation.
	 * </p>
	 *
	 * @see DropTarget#fileDrops()
	 */
	public static final String FILE_DROPS = "fileDrops";

	/** Entry of a {@link #FILE_DROPS} operation holding the {@link DropMode#wireName()} of its mode. */
	public static final String FILE_DROP_MODE = "mode";

	/**
	 * Entry of a {@link #FILE_DROPS} operation holding the accepted file types in the form of
	 * {@link UploadSupport#acceptAttribute(String)}, {@code null} for files of every type.
	 */
	public static final String FILE_DROP_ACCEPT = UploadSupport.ACCEPT;

	/**
	 * Entry of a {@link #FILE_DROPS} operation telling whether it takes several files dropped at
	 * once.
	 */
	public static final String FILE_DROP_MULTIPLE = "multiple";

	/**
	 * State key holding the verdicts answered to the {@link #CMD_FILE_DROP_PROBE probes} of the files
	 * dragged over the control, in the form of the {@link #DROP_VERDICTS}.
	 *
	 * <p>
	 * A verdict that is neither an acceptance nor a refusal with a reason has the entry
	 * {@link #VERDICT_NOT_OFFERED}.
	 * </p>
	 */
	public static final String FILE_DROP_VERDICTS = "fileDropVerdicts";

	/**
	 * Entry set on a {@link #FILE_DROP_VERDICTS} verdict of a place where none of the
	 * {@link #FILE_DROPS} applies: a target enclosing the control may take the files. Absent in every
	 * other verdict, which is final.
	 */
	public static final String VERDICT_NOT_OFFERED = "notOffered";

	/**
	 * The command the client sends while files hover a target, asking whether they would be accepted
	 * right there; answered in {@link #FILE_DROP_VERDICTS}.
	 *
	 * @see FileDropProbeArguments
	 */
	public static final String CMD_FILE_DROP_PROBE = "fileDropProbe";

	/** The command applying a drop the client made, see {@link DropArguments}. */
	public static final String CMD_DROP = "drop";

	/**
	 * The command the client sends while a drag hovers a target, asking whether a drop right there
	 * would be accepted; answered in {@link #DROP_VERDICTS}.
	 *
	 * @see DropProbeArguments
	 */
	public static final String CMD_DROP_PROBE = "dropProbe";

	/**
	 * The objects of a drop resolved from the source control the client named: either the source
	 * and its dragged objects, or the reason the drop cannot be made.
	 *
	 * @param source
	 *        The control the drag started in, {@code null} if the drop is refused.
	 * @param kind
	 *        The {@link DragSourceControl#dragKind() kind} of the drag, {@code null} for a drag
	 *        without a kind and if the drop is refused.
	 * @param items
	 *        The dragged items, {@code null} if the drop is refused.
	 * @param refusal
	 *        Why the drop cannot be made, {@code null} if it can.
	 */
	public record Dragged(ReactControl source, String kind, List<DraggedObject> items, ResKey refusal) {

		/**
		 * The objects of a drop that cannot be made for the given reason.
		 */
		public static Dragged refused(ResKey reason) {
			return new Dragged(null, null, null, reason);
		}

	}

	/**
	 * The {@link DropPlace#location(DropMode) place} of a drop resolved from its client-side
	 * identities: either the {@link DropRequest} to put to the drop target together with the place
	 * it was made at, or the reason it cannot be made.
	 *
	 * @param request
	 *        The drop to check, {@code null} if it is refused.
	 * @param place
	 *        Where the drop was made, {@code null} if it is refused.
	 * @param refusal
	 *        Why the drop cannot be made, {@code null} if it can.
	 */
	private record Resolved(DropRequest request, DropPlace place, ResKey refusal) {

		static Resolved refused(ResKey reason) {
			return new Resolved(null, null, reason);
		}

	}

	/**
	 * The {@link DropPlace} a drop names: either the place and the location it yields for each mode,
	 * or the reason it cannot be resolved.
	 *
	 * @param place
	 *        Where the drop is made, {@code null} if it cannot be resolved.
	 * @param locations
	 *        The location of the drop for a mode, {@code null} if the place cannot be resolved.
	 * @param refusal
	 *        Why the place cannot be resolved, {@code null} if it can.
	 */
	private record Placed(DropPlace place, Function<DropMode, DropLocation> locations, ResKey refusal) {

		static Placed refused(ResKey reason) {
			return new Placed(null, null, reason);
		}

	}

	/**
	 * The verdicts answered to the probes of the running drag, see {@link #DROP_VERDICTS}.
	 */
	private static final class Verdicts {

		/** The {@link ProbeArguments#getDrag() drag} the {@link #_byProbe verdicts} belong to. */
		private String _drag;

		private Map<String, Object> _byProbe = new LinkedHashMap<>();

		/**
		 * Records the verdict on the given probe, and returns all verdicts of its drag.
		 */
		Map<String, Object> add(ProbeArguments args, Map<String, Object> verdict) {
			String drag = args.getDrag();
			if (!drag.equals(_drag)) {
				_drag = drag;
				_byProbe = new LinkedHashMap<>();
			}
			_byProbe.put(args.getProbe(), verdict);
			return new LinkedHashMap<>(_byProbe);
		}

	}

	private final ReactControl _owner;

	/** What dropped objects are done with, {@code null} while the owner accepts no drop. */
	private DropTarget _target;

	/** The verdicts on the probes of dragged objects, see {@link #DROP_VERDICTS}. */
	private final Verdicts _verdicts = new Verdicts();

	/** The verdicts on the probes of dragged files, see {@link #FILE_DROP_VERDICTS}. */
	private final Verdicts _fileVerdicts = new Verdicts();

	/**
	 * Creates a {@link DropSupport}.
	 *
	 * @param owner
	 *        The control accepting the drops.
	 */
	public DropSupport(ReactControl owner) {
		_owner = owner;
	}

	/**
	 * The control of the owner's window the given reference designates - its control id or its
	 * semantic address -, or {@code null} if none is (or the reference is missing).
	 *
	 * @see ScriptingSession#controlOf(String)
	 */
	public ReactControl registeredControl(String reference) {
		return ScriptingSession.forWindowOf(_owner).controlOf(reference);
	}

	/**
	 * Resolves the dragged objects a client drop names through the {@link DragSourceControl} the
	 * {@link DropArguments#getSource() source} designates.
	 *
	 * <p>
	 * A drop from a control that is no drag source or has dragging switched off, of a kind that is
	 * not among the accepted ones,
	 * naming no object the source still displays, or including an object the source does not let be
	 * {@link DragSourceControl#isDraggable(Object) dragged} is refused.
	 * </p>
	 *
	 * @param accepted
	 *        The {@link DragSourceControl#dragKind() kinds} the owner accepts a drop of.
	 * @param args
	 *        The client drop.
	 */
	public Dragged dragged(AcceptedKinds accepted, DropArguments args) {
		return dragged(accepted, registeredControl(args.getSource()), args.getKeys(), args.isSelection());
	}

	private Dragged dragged(AcceptedKinds accepted, ReactControl sourceControl, List<String> keys,
			boolean selection) {
		if (!(sourceControl instanceof DragSourceControl source)) {
			return Dragged.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		if (!source.isDragEnabled() || !accepted.accepts(source.dragKind())) {
			return Dragged.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		List<DraggedObject> items = selection ? source.dragSelection() : source.dragObjects(keys);
		if (items.isEmpty()) {
			return Dragged.refused(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
		}
		ResKey refusal = dragRefusal(sourceControl, items);
		if (refusal != null) {
			return Dragged.refused(refusal);
		}
		return new Dragged(sourceControl, source.dragKind(), items, null);
	}

	/**
	 * Why the given objects cannot be dragged out of the given control, {@code null} if they can.
	 *
	 * @param sourceControl
	 *        The control the objects are dragged out of.
	 * @param items
	 *        The dragged objects.
	 */
	public static ResKey dragRefusal(ReactControl sourceControl, List<DraggedObject> items) {
		if (!(sourceControl instanceof DragSourceControl source) || !source.isDragEnabled()) {
			return I18NConstants.ERROR_DROP_NOT_ACCEPTED;
		}
		for (DraggedObject item : items) {
			if (!source.isDraggable(item.object())) {
				return I18NConstants.ERROR_DROP_NOT_DRAGGABLE;
			}
		}
		return null;
	}

	/**
	 * Makes the owner accept a drop of the objects the given target accepts, and apply such a drop
	 * through it.
	 *
	 * <p>
	 * The owner announces the target to the client with {@link #targetState()}.
	 * </p>
	 *
	 * @param target
	 *        What dropped objects are done with, or {@code null} to accept no drop.
	 */
	public void setTarget(DropTarget target) {
		_target = target;
		if (target != null) {
			target.setOwner(_owner);
		}
	}

	/**
	 * What dropped objects are done with, {@code null} while the owner accepts no drop.
	 */
	public DropTarget getTarget() {
		return _target;
	}

	/**
	 * The state announcing the {@link #setTarget(DropTarget) target} to the client: the values of
	 * {@link #DROP_ACCEPTS_ANY}, {@link #DROP_ACCEPTS}, {@link #DROP_MODES},
	 * {@link #DROP_MODES_BY_KIND}, and those of {@link #fileTargetState()}, by state key.
	 *
	 * <p>
	 * The owner puts them into its state whenever the target or its answers change.
	 * </p>
	 */
	public Map<String, Object> targetState() {
		DropTarget target = _target;
		AcceptedKinds accepted = target == null ? AcceptedKinds.NONE : target.acceptedKinds();
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(DROP_ACCEPTS_ANY, Boolean.valueOf(accepted.any()));
		result.put(DROP_ACCEPTS, List.copyOf(accepted.kinds()));
		result.put(DROP_MODES, target == null ? List.of() : wireNames(target.dropModes()));
		Map<String, List<String>> modesByKind = new LinkedHashMap<>();
		if (target != null) {
			for (String kind : accepted.kinds()) {
				modesByKind.put(kind, wireNames(target.dropModes(kind)));
			}
		}
		result.put(DROP_MODES_BY_KIND, modesByKind);
		result.putAll(fileTargetState());
		return result;
	}

	/**
	 * The part of {@link #targetState()} about files, for an owner announcing by itself which dragged
	 * objects it accepts: the value of {@link #FILE_DROPS}, and with file drops offered also the
	 * {@link UploadSupport#MAX_UPLOAD_SIZE}, by state key.
	 */
	public Map<String, Object> fileTargetState() {
		DropTarget target = _target;
		List<FileDropOffer> offers = target == null ? List.of() : target.fileDrops();
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(FILE_DROPS, offers.stream().map(DropSupport::fileDropState).toList());
		if (!offers.isEmpty()) {
			result.put(UploadSupport.MAX_UPLOAD_SIZE, Long.valueOf(UploadSupport.maxUploadSize()));
		}
		return result;
	}

	private static Map<String, Object> fileDropState(FileDropOffer offer) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(FILE_DROP_MODE, offer.mode().wireName());
		result.put(FILE_DROP_ACCEPT, UploadSupport.acceptAttribute(offer.accept()));
		result.put(FILE_DROP_MULTIPLE, Boolean.valueOf(offer.multiple()));
		return result;
	}

	/**
	 * Resolves the client-side identities a drop names.
	 *
	 * <p>
	 * The dragged objects are resolved by the {@link DragSourceControl} the
	 * {@link DropArguments#getSource() source} designates (see
	 * {@link #dragged(AcceptedKinds, DropArguments)}), the place by the owner. A drop on an owner
	 * without a {@link #setTarget(DropTarget) target}, naming an unknown zone, or naming an item
	 * the owner no longer displays is refused. A target offering only drops on the control as a
	 * whole ignores the item: the place is then the one beside the items. Beside the items, the place
	 * is the one of the {@link DropPlaceArguments#getRegion() region} the drop names, if any. A point the client
	 * reports is {@link DropLocation#at(DropPoint) attached} to the location of each mode.
	 * </p>
	 */
	private Resolved resolve(DropArguments args, DropPlace.Resolver places) {
		DropTarget target = _target;
		if (target == null) {
			return Resolved.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		return resolve(target, dragged(target.acceptedKinds(), args), args.getTargetKey(),
			DropZone.fromWire(args.getZone()), args.getRegion(), point(args), places);
	}

	/**
	 * Resolves a drop of the given objects at the item of the given key and the given zone of it.
	 *
	 * @see #resolve(DropArguments, DropPlace.Resolver)
	 */
	private Resolved resolve(DropTarget target, Dragged dragged, String targetKey, DropZone targetZone,
			String region, DropPoint point, DropPlace.Resolver places) {
		if (dragged.refusal() != null) {
			return Resolved.refused(dragged.refusal());
		}

		Placed placed = placed(target.dropModes(), targetKey, targetZone, region, point, places);
		if (placed.refusal() != null) {
			return Resolved.refused(placed.refusal());
		}
		return new Resolved(
			new DropRequest(dragged.source(), dragged.kind(), dragged.items(), placed.locations()),
			placed.place(), null);
	}

	/**
	 * Resolves the item of the given key and the given zone of it into the place of a drop on
	 * operations of the given modes, see {@link #resolve(DropArguments, DropPlace.Resolver)}.
	 */
	private static Placed placed(Collection<DropMode> modes, String targetKey, DropZone targetZone,
			String region, DropPoint point, DropPlace.Resolver places) {
		String itemKey = null;
		DropZone zone = DropZone.NONE;
		if (!modes.stream().allMatch(mode -> mode == DropMode.CONTROL)) {
			zone = targetZone;
			if (zone == null) {
				return Placed.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
			}
			if (targetKey != null && !targetKey.isEmpty()) {
				itemKey = targetKey;
			} else {
				zone = DropZone.NONE;
			}
		}
		boolean onRegion = itemKey == null && region != null && !region.isEmpty();
		DropPlace place = onRegion ? places.region(region) : places.place(itemKey, zone);
		if (place == null) {
			return Placed.refused(unresolved(onRegion ? region : itemKey));
		}
		return new Placed(place, point == null ? place::location : mode -> {
			DropLocation location = place.location(mode);
			return location == null ? null : location.at(point);
		}, null);
	}

	/**
	 * Why nothing can be dropped at the item or the {@link DropPlaceArguments#getRegion() region} of the
	 * given key, which the control does not resolve.
	 *
	 * @param key
	 *        The key the client names, {@code null} for a place beside the items and the regions.
	 */
	public static ResKey unresolved(String key) {
		return key == null ? I18NConstants.ERROR_DROP_NOT_ACCEPTED
			: I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE;
	}

	/**
	 * Resolves the place files are dropped at, for the given operations of the target.
	 */
	private static Placed placed(List<FileDropOffer> offers, DropPlaceArguments args, DropPlace.Resolver places) {
		return placed(offers.stream().map(FileDropOffer::mode).toList(), args.getTargetKey(),
			DropZone.fromWire(args.getZone()), args.getRegion(), point(args), places);
	}

	/**
	 * The point a drop is made at, {@code null} if the client reports none.
	 *
	 * @see DropPlaceArguments#getX()
	 */
	private static DropPoint point(DropPlaceArguments args) {
		Double x = args.getX();
		Double y = args.getY();
		if (x == null || y == null) {
			return null;
		}
		return new DropPoint(x.doubleValue(), y.doubleValue());
	}

	/**
	 * Applies a drop the client made on the owner.
	 *
	 * <p>
	 * The arguments name client-side identities only, so both ends of the gesture are resolved by
	 * the control that owns them. A drop the resolution or the {@link DropTarget#check(DropRequest)
	 * target's check} refuses is answered with a warning naming the reason and not applied - the
	 * client-side acceptance check that precedes it narrows the gesture for the user, it does not
	 * decide it.
	 * </p>
	 *
	 * @param args
	 *        The client drop.
	 * @param places
	 *        Resolves the item the drop names into the place it was made at.
	 */
	public void drop(DropArguments args, DropPlace.Resolver places) {
		Resolved resolved = resolve(args, places);
		if (resolved.refusal() != null) {
			throw refused(resolved.refusal());
		}
		apply(resolved.request());
	}

	/**
	 * Applies a drop of the owner's own items at another place of the owner, made by the keyboard
	 * instead of the mouse.
	 *
	 * <p>
	 * The owner is the {@link DragSourceControl drag source} of the items, the drop goes the way of
	 * one made by the mouse at the same place (see {@link #drop(DropArguments, DropPlace.Resolver)}):
	 * the same resolution, the same {@link DropTarget#check(DropRequest) check} and the same refusal.
	 * </p>
	 *
	 * @param keys
	 *        The client-side keys of the moved items.
	 * @param targetKey
	 *        The client-side key of the item the items are dropped at.
	 * @param zone
	 *        The zone of that item the items are dropped in.
	 * @param places
	 *        Resolves the item into the place the drop is made at.
	 */
	public void dropOwn(List<String> keys, String targetKey, DropZone zone, DropPlace.Resolver places) {
		DropTarget target = _target;
		if (target == null) {
			throw refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
		}
		Resolved resolved =
			resolve(target, dragged(target.acceptedKinds(), _owner, keys, false), targetKey, zone, null, null, places);
		if (resolved.refusal() != null) {
			throw refused(resolved.refusal());
		}
		apply(resolved.request());
	}

	/**
	 * Answers whether a drop right where a drag hovers would be accepted, without applying it.
	 *
	 * <p>
	 * The drop is resolved exactly like {@link #drop(DropArguments, DropPlace.Resolver) a drop} and
	 * then put to the {@link DropTarget#check(DropRequest) target's check}; an acceptance is answered
	 * with the {@link DropPlace#marker(DropLocation) marker} of the location it accepts the drop at.
	 * </p>
	 *
	 * @param args
	 *        The probe.
	 * @param places
	 *        Resolves the item the probe names into the place it was made at.
	 * @return All verdicts of the probe's drag, the value of the owner's {@link #DROP_VERDICTS}
	 *         state.
	 *
	 * @see #answerProbe(DropProbeArguments, ResKey, DropMarker, String)
	 */
	public Map<String, Object> probe(DropProbeArguments args, DropPlace.Resolver places) {
		Resolved resolved = resolve(args, places);
		ResKey refusal = resolved.refusal();
		DropMarker marker = null;
		String markerKey = null;
		if (refusal == null) {
			DropVerdict verdict = _target.check(resolved.request());
			refusal = verdict.reason();
			if (verdict.isAccepted()) {
				marker = resolved.place().marker(verdict.location());
				markerKey = resolved.place().markerKey(marker);
			}
		}
		return answerProbe(args, refusal, marker, markerKey);
	}

	/**
	 * Whether files can currently be dropped on the owner: its state of the command
	 * {@link UploadArguments#COMMAND_NAME}, see {@link ReactControl#scriptingCommandState(String)}.
	 *
	 * @see DropTarget#fileDropState()
	 */
	public ExecutableState uploadState() {
		return _target == null
			? ExecutableState.createDisabledState(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED)
			: _target.fileDropState();
	}

	/**
	 * Applies the upload a client drops files with: the files, and the place of the drop as text
	 * parts named like the {@link DropPlaceArguments}.
	 *
	 * @param parts
	 *        The parts of the upload, the files among them under the name
	 *        {@link UploadSupport#FILE_PART}.
	 * @param places
	 *        Resolves the item the drop names into the place it was made at.
	 *
	 * @see #dropFiles(DropPlaceArguments, List, DropPlace.Resolver)
	 */
	public void upload(Collection<Part> parts, DropPlace.Resolver places) {
		DropPlaceArguments args;
		List<BinaryData> files;
		try {
			args = UploadParts.readParameters(DropPlaceArguments.class, parts);
			files = UploadSupport.toBinaryData(parts);
		} catch (IOException ex) {
			throw new UncheckedIOException("Reading the dropped files failed.", ex);
		}
		dropFiles(args, files, places);
	}

	/**
	 * Applies a drop of files from outside the browser.
	 *
	 * <p>
	 * The place is resolved like that of a {@link #drop(DropArguments, DropPlace.Resolver) drop of
	 * objects}, its locations are fixed before the first file is applied. The target decides on each
	 * file, see {@link DropTarget#onFileDrop(FileDropEvent)}. A drop on an owner that offers no
	 * {@link DropTarget#fileDrops() file drops} is refused.
	 * </p>
	 *
	 * @param args
	 *        The place of the drop.
	 * @param files
	 *        The dropped files; without any, nothing happens.
	 * @param places
	 *        Resolves the item the drop names into the place it was made at.
	 */
	public void dropFiles(DropPlaceArguments args, List<BinaryData> files, DropPlace.Resolver places) {
		if (files.isEmpty()) {
			return;
		}
		List<FileDropOffer> offers = _target == null ? List.of() : _target.fileDrops();
		if (offers.isEmpty()) {
			throw refused(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
		}
		Placed placed = placed(offers, args, places);
		if (placed.refusal() != null) {
			throw refused(placed.refusal());
		}
		Map<DropMode, DropLocation> locations = new EnumMap<>(DropMode.class);
		for (DropMode mode : DropMode.values()) {
			DropLocation location = placed.locations().apply(mode);
			if (location != null) {
				locations.put(mode, location);
			}
		}
		_target.onFileDrop(new FileDropEvent(files, locations));
	}

	/**
	 * Answers whether files hovering the owner from outside the browser would be accepted, without
	 * applying anything.
	 *
	 * @param args
	 *        The probe.
	 * @param places
	 *        Resolves the item the probe names into the place it was made at.
	 * @return All verdicts of the probe's drag, the value of the owner's {@link #FILE_DROP_VERDICTS}
	 *         state.
	 *
	 * @see DropTarget#checkFiles(FileDropRequest)
	 */
	public Map<String, Object> probeFiles(FileDropProbeArguments args, DropPlace.Resolver places) {
		return _fileVerdicts.add(args, checkFiles(args, places));
	}

	private Map<String, Object> checkFiles(FileDropProbeArguments args, DropPlace.Resolver places) {
		List<FileDropOffer> offers = _target == null ? List.of() : _target.fileDrops();
		if (offers.isEmpty()) {
			return notOfferedState();
		}
		Placed placed = placed(offers, args, places);
		if (placed.refusal() != null) {
			return verdictState(placed.refusal(), null, null);
		}
		DropVerdict verdict = _target.checkFiles(new FileDropRequest(args.getTypes(), placed.locations()));
		if (!verdict.isOffered()) {
			return notOfferedState();
		}
		if (!verdict.isAccepted()) {
			return verdictState(verdict.reason(), null, null);
		}
		DropMarker marker = placed.place().marker(verdict.location());
		return verdictState(null, marker, placed.place().markerKey(marker));
	}

	private static Map<String, Object> notOfferedState() {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(VERDICT_ACCEPTED, Boolean.FALSE);
		result.put(VERDICT_NOT_OFFERED, Boolean.TRUE);
		return result;
	}

	/**
	 * Applies the given drop through the {@link #setTarget(DropTarget) target}, at the location its
	 * {@link DropTarget#check(DropRequest) check} accepts it at, unless the check refuses it.
	 */
	private void apply(DropRequest request) {
		DropVerdict verdict = _target.check(request);
		if (!verdict.isAccepted()) {
			throw refused(verdict.reason());
		}
		_target.onDrop(request.event(verdict.location()));
	}

	/**
	 * The {@link #DROP_MODES} state value announcing the given modes.
	 */
	public static List<String> wireNames(Set<DropMode> modes) {
		List<String> result = new ArrayList<>(modes.size());
		for (DropMode mode : modes) {
			result.add(mode.wireName());
		}
		return result;
	}

	/**
	 * Records the verdict on a probe without a marker.
	 *
	 * @see #answerProbe(DropProbeArguments, ResKey, DropMarker, String)
	 */
	public Map<String, Object> answerProbe(DropProbeArguments args, ResKey refusal) {
		return answerProbe(args, refusal, null, null);
	}

	/**
	 * Records the verdict on a probe, and returns all verdicts of the probe's drag as the value of
	 * the owner's {@link #DROP_VERDICTS} state.
	 *
	 * @param args
	 *        The probe.
	 * @param refusal
	 *        Why a drop at the probed target is refused, {@code null} if it is accepted.
	 * @param marker
	 *        What the client draws for an accepted drop, {@code null} for nothing beyond its own
	 *        feedback. Ignored for a refusal.
	 * @param markerKey
	 *        The client-side key of the item the marker is drawn at, {@code null} for a marker of
	 *        the control as a whole.
	 */
	public Map<String, Object> answerProbe(DropProbeArguments args, ResKey refusal, DropMarker marker,
			String markerKey) {
		return _verdicts.add(args, verdictState(refusal, marker, markerKey));
	}

	/**
	 * The entry of a verdict in the state of the owner, see {@link #DROP_VERDICTS}.
	 */
	private static Map<String, Object> verdictState(ResKey refusal, DropMarker marker, String markerKey) {
		Map<String, Object> verdict = new LinkedHashMap<>();
		verdict.put(VERDICT_ACCEPTED, Boolean.valueOf(refusal == null));
		if (refusal != null) {
			verdict.put(VERDICT_REASON, Resources.getInstance().getString(refusal));
		} else if (marker != null) {
			verdict.put(VERDICT_MARKER, marker.wireName());
			if (markerKey != null) {
				verdict.put(VERDICT_MARKER_KEY, markerKey);
			}
		}
		return verdict;
	}

	/**
	 * The exception answering a drop that is refused for the given reason.
	 *
	 * <p>
	 * A refused drop is no malfunction but a refusal like that of a command its executability rule
	 * forbids: the exception is the {@link CommandErrors#notExecutable(ExecutableState) warning}
	 * of such a command, naming the reason.
	 * </p>
	 *
	 * @return The exception to throw.
	 */
	public static TopLogicException refused(ResKey reason) {
		return CommandErrors.notExecutable(ExecutableState.createDisabledState(reason));
	}

}
