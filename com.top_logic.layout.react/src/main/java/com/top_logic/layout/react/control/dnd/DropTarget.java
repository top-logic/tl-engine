/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.List;
import java.util.Set;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.tool.execution.ExecutableState;

/**
 * What a control does with objects dropped on it, and what it accepts a drop of.
 *
 * <p>
 * A target consists of drop operations, each of a {@link DropMode}: on the control as a whole, onto
 * an item, or inserting among the items. The {@link #dropModes() modes} of the operations reach
 * the client, which splits an item into the {@link DropZone zones} they need; the control resolves
 * the item and the zone a drop is made in into the {@link DropLocation} of each mode, and the target
 * {@link #check(DropRequest) decides} which operation, if any, accepts the drop at the location of
 * its mode.
 * </p>
 *
 * <p>
 * Acceptance is decided in two stages. The {@link #acceptedKinds() accepted kinds} reach the
 * client, which uses them while a drag moves over the control to tell the user whether a drop is
 * possible at all; the same kinds are checked again against the
 * {@link DragSourceControl#dragKind() source's kind} when the drop arrives, so a client announcing a
 * drop the control never offered is refused. Whatever else makes a particular drop impossible — the
 * objects, the location — is decided by {@link #check(DropRequest)}, which has the resolved objects
 * at hand.
 * </p>
 *
 * <p>
 * The check is asked twice: while a drag hovers a target, the client probes it so the user sees
 * whether the target under the pointer takes the dragged objects - and where, or why not; and once
 * more when the drop arrives, before {@link #onDrop(DropEvent)} is called with the location the
 * check accepted the drop at - a refused drop never reaches {@link #onDrop(DropEvent)}.
 * </p>
 *
 * <p>
 * Files dragged from outside the browser are no objects of a {@link DragSourceControl}: they are
 * taken by operations of their own, announced as {@link #fileDrops()}, probed with
 * {@link #checkFiles(FileDropRequest)} and applied by {@link #onFileDrop(FileDropEvent)}. By default,
 * a target takes no files.
 * </p>
 *
 * <p>
 * A target whose {@link #acceptedKinds()}, {@link #dropModes()} or {@link #fileDrops()} answer changes over its life
 * tells the control displaying it to announce the change to the client again (for a table:
 * {@link com.top_logic.layout.react.control.table.TableViewControl#refreshDropTarget()}).
 * </p>
 *
 * @see DragSourceControl
 */
public interface DropTarget {

	/**
	 * Tells this target the control it takes the drops of.
	 *
	 * <p>
	 * Called when the target is set at the control. A target that applies a drop only after an answer
	 * of the user needs it to find out whether the control is still displayed then. By default, the
	 * control is ignored.
	 * </p>
	 *
	 * @param owner
	 *        The control objects and files are dropped on.
	 */
	default void setOwner(ReactControl owner) {
		// Drops are applied at once.
	}

	/**
	 * The {@link DragSourceControl#dragKind() kinds} of the drags this target accepts.
	 */
	AcceptedKinds acceptedKinds();

	/**
	 * The modes of the operations this target currently offers.
	 *
	 * <p>
	 * The control announces them to the client, which splits an item into the zones the modes need:
	 * an insertion between two items needs the upper and the lower part of an item told apart, a
	 * drop onto an item its middle, a drop on the control as a whole no item at all.
	 * </p>
	 *
	 * @return The modes, in the order {@link #check(DropRequest)} tries them by default. A drop on
	 *         the control as a whole by default.
	 */
	default Set<DropMode> dropModes() {
		return Set.of(DropMode.CONTROL);
	}

	/**
	 * The modes of the operations this target currently offers for a drag of the given kind.
	 *
	 * <p>
	 * The client splits an item by the modes of the kind it drags. A target that inserts the objects
	 * of one kind among its items and drops the objects of another kind onto an item therefore splits
	 * an item in halves for the first kind and takes it as a whole for the second - in thirds, which
	 * {@link #dropModes() all its modes} together need, the middle would refuse the first kind and
	 * the upper and lower part the second.
	 * </p>
	 *
	 * @param kind
	 *        One of the {@link AcceptedKinds#kinds() listed kinds} the target accepts.
	 * @return The modes of the operations accepting a drag of the kind, in the order of
	 *         {@link #dropModes()}. By default all of {@link #dropModes()}.
	 */
	default Set<DropMode> dropModes(String kind) {
		return dropModes();
	}

	/**
	 * Whether this target accepts the given drop, and at which location.
	 *
	 * <p>
	 * A target with several operations tries them in its order: the first operation that accepts
	 * the drag's kind, finds a location for its mode in the request, and accepts the drop there
	 * wins. Asked for every place the pointer moves over during a drag, and again before
	 * {@link #onDrop(DropEvent)}, so it must not modify anything and must decide the same way for
	 * the same request.
	 * </p>
	 *
	 * @param request
	 *        The drop in question: the dragged objects and the location of the drop for each mode.
	 * @return The {@link DropVerdict#accepted(DropLocation) acceptance} at the location of the
	 *         winning operation, or a {@link DropVerdict#refused(com.top_logic.basic.util.ResKey)
	 *         refusal} naming the reason the user is shown. By default, the drop is accepted at the
	 *         location of the first of the {@link #dropModes()} the request has one for.
	 */
	default DropVerdict check(DropRequest request) {
		for (DropMode mode : dropModes()) {
			DropLocation location = request.location(mode);
			if (location != null) {
				return DropVerdict.accepted(location);
			}
		}
		return DropVerdict.refused(I18NConstants.ERROR_DROP_NOT_ACCEPTED);
	}

	/**
	 * Applies a drop.
	 *
	 * <p>
	 * Called only for a drop {@link #check(DropRequest)} accepts, at the location of the accepting
	 * verdict. A target with several operations applies the drop through the operation that
	 * accepts {@link DropRequest#of(DropEvent) a request of exactly this location}.
	 * </p>
	 *
	 * @param event
	 *        The dragged objects and the location the drop is applied at.
	 */
	void onDrop(DropEvent event);

	/**
	 * Applies a drop, and runs the given follow-up once the drop is applied.
	 *
	 * <p>
	 * A target whose application of a drop may come to an end only later - after the user answered
	 * a question, say - runs the follow-up then, and not at all where the application is abandoned.
	 * By default, the drop is applied by {@link #onDrop(DropEvent)} and the follow-up runs right
	 * after it.
	 * </p>
	 *
	 * @param event
	 *        The dragged objects and the location the drop is applied at.
	 * @param onApplied
	 *        Runs once the drop is applied.
	 */
	default void onDrop(DropEvent event, Runnable onApplied) {
		onDrop(event);
		onApplied.run();
	}

	/**
	 * The operations this target currently offers for files dragged from outside the browser, in the
	 * order they are tried.
	 *
	 * <p>
	 * They are independent of the {@link #acceptedKinds()} and the {@link #dropModes()}, which are
	 * those of the operations taking objects.
	 * </p>
	 */
	default List<FileDropOffer> fileDrops() {
		return List.of();
	}

	/**
	 * Whether any of the {@link #fileDrops()} can currently take files, wherever they are dropped.
	 *
	 * <p>
	 * An operation may be offered to the client only to tell the user why it takes no files. A target
	 * offering such operations answers their reason here, if there is no other.
	 * </p>
	 *
	 * @return By default, executable if there are {@link #fileDrops()}.
	 */
	default ExecutableState fileDropState() {
		return fileDrops().isEmpty()
			? ExecutableState.createDisabledState(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED)
			: ExecutableState.EXECUTABLE;
	}

	/**
	 * Whether this target accepts the given files, and at which location.
	 *
	 * <p>
	 * Asked while the files are dragged, when only their number and content types are known; the
	 * files themselves are decided on by {@link #onFileDrop(FileDropEvent)}. A check that depends on
	 * more than that must accept. Must not modify anything.
	 * </p>
	 *
	 * @param request
	 *        What is known of the files, and the location of the drop for each mode.
	 * @return The acceptance at the location of the operation taking the files, a refusal naming the
	 *         reason the user is shown, or a verdict that is {@link DropVerdict#isOffered() not
	 *         offered} where none of the {@link #fileDrops()} applies at the place. The latter by
	 *         default.
	 */
	default DropVerdict checkFiles(FileDropRequest request) {
		return DropVerdict.notOffered(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
	}

	/**
	 * Applies a drop of files.
	 *
	 * <p>
	 * The target decides on each file with the file at hand and reports a refused one to the user,
	 * the others are applied regardless. A drop that is refused as a whole is answered with an
	 * exception, as it is by default.
	 * </p>
	 *
	 * @param event
	 *        The files and the location of the drop for each mode.
	 */
	default void onFileDrop(FileDropEvent event) {
		throw DropSupport.refused(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
	}

	/**
	 * Applies a drop of files, and runs the given follow-up once the last file has been settled:
	 * processed, abandoned by the user, or reported as failed.
	 *
	 * <p>
	 * By default, the files are applied by {@link #onFileDrop(FileDropEvent)} and the follow-up runs
	 * right after it. A target that asks the user while processing a file runs it later. A drop
	 * refused with an exception, or given up by the user as a whole, does not run it.
	 * </p>
	 *
	 * @param event
	 *        The files and the location of the drop for each mode.
	 * @param onSettled
	 *        Runs once all files are settled.
	 */
	default void onFileDrop(FileDropEvent event, Runnable onSettled) {
		onFileDrop(event);
		onSettled.run();
	}

	/**
	 * Whether this target takes the given one of the dropped files, and at which location.
	 *
	 * <p>
	 * Allows distributing the files of one drop to several targets. The decision is the one
	 * {@link #onFileDrop(FileDropEvent)} makes for the file in the current situation. Must not modify
	 * anything.
	 * </p>
	 *
	 * @param event
	 *        The drop.
	 * @param file
	 *        One of the {@link FileDropEvent#files() files} of the drop.
	 * @return As for {@link #checkFiles(FileDropRequest)}, not offered by default.
	 */
	default DropVerdict checkFile(FileDropEvent event, BinaryData file) {
		return DropVerdict.notOffered(I18NConstants.ERROR_FILE_DROP_NOT_ACCEPTED);
	}

}
