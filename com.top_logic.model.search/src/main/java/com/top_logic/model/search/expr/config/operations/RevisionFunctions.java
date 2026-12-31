/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.I18NConstants.ERROR_UNEXPECTED_TYPE__EXPECTED_VAL_EXPR;
import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.LastChangeRevision;
import com.top_logic.element.changelog.SubtreeFilter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.LifecycleStorageCreated;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.AccessLike;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.revision.I18NConstants;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script functions accessing the history of business objects.
 */
@ScriptPrefix("")
public class RevisionFunctions extends TLScriptFunctions {

	/** Name of the reference of a business object to its account. */
	private static final String ACCOUNT_REFERENCE = "account";

	/**
	 * Determines the revision that was valid at the given time, i.e. the latest revision created not
	 * later than the given date.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>revisionAt(dateTime(2023,8,28,12))</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <table>
	 * <thead>
	 * <tr><th>Revision</th> <th>Date</th> <th>Author</th>
	 * </tr>
	 * </thead>
	 * <tbody>
	 * <tr><td>6.040</td> <td>28.09.2023, 10:40:15</td> <td>Clever, Fred</td>
	 * </tr>
	 * </tbody>
	 * </table>
	 *
	 * <p>
	 * This determines the revision that was current at 12 noon on September 28, 2023. In this
	 * example revision 6040.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>revisionAt(dateTime(2023,8,28))</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <table>
	 * <thead>
	 * <tr><th>Revision</th> <th>Date</th> <th>Author</th>
	 * </tr>
	 * </thead>
	 * <tbody>
	 * <tr><td>6.004</td> <td>27.09.2023, 14:56:54</td> <td>Super, Administrator</td>
	 * </tr>
	 * </tbody>
	 * </table>
	 *
	 * <p>
	 * This determines the revision that was current on September 28, 2023 at midnight. In this
	 * example revision 6004.
	 * </p>
	 *
	 * <p>
	 * <b>Example 3</b>
	 * </p>
	 *
	 * <pre>revisionAt(now())</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <table>
	 * <thead>
	 * <tr><th>Revision</th> <th>Date</th> <th>Author</th>
	 * </tr>
	 * </thead>
	 * <tbody>
	 * <tr><td>7.989</td> <td>21.11.2023, 07:58:10</td> <td></td>
	 * </tr>
	 * </tbody>
	 * </table>
	 *
	 * <p>
	 * <code>now()</code> is used to determine the revision that is current at the time of execution.
	 * In this example revision 7989.
	 * </p>
	 *
	 * @param dateTime
	 *        The time at which the revision should be determined. Type: Time.
	 * @return The revision that was current at the given time.
	 */
	@Label("Revision at a time")
	@SideEffectFree
	@Unfiltered
	@CallDependent(CallProperties.ConstantForNull.class)
	public static Revision revisionAt(Object dateTime) {
		if (dateTime == null) {
			return null;
		}
		Revision requested = HistoryUtils.getRevisionAt(asDate(CALL, dateTime).getTime());
		Revision latest = HistoryUtils.getSessionRevision();
		return requested.compareTo(latest) > 0 ? latest : requested;
	}

	/**
	 * Determines the revision that belongs to a given commit.
	 *
	 * @param commit
	 *        The commit number of the revision to be determined. Type: Number.
	 * @return The revision for a given commit number.
	 */
	@Label("Revision to a commit")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Revision revisionForCommit(@Mandatory Object commit) {
		long commitNumber = asLong(CALL, commit);
		if (commitNumber < 0) {
			throw new TopLogicException(I18NConstants.ERROR_NEGATIVE_COMMIT_NR__EXPR_COMMIT.fill(CALL, commitNumber));
		} else if (commitNumber == Revision.INITIAL.getCommitNumber()) {
			return Revision.INITIAL;
		} else if (commitNumber == Revision.CURRENT.getCommitNumber()) {
			return Revision.CURRENT;
		} else if (commitNumber > HistoryUtils.getHistoryManager().getSessionRevision()) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_COMMIT_NR__EXPR_COMMIT.fill(CALL, commitNumber));
		}
		return HistoryUtils.getRevision(commitNumber);
	}

	/**
	 * Determines the revision in which a business object exists.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$historicObject.revision()</pre>
	 *
	 * <p>
	 * <b>Output:</b> r42
	 * </p>
	 *
	 * <p>
	 * If the given business object <code>historicObject</code> is in revision r42.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>$currentObject.revision()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>CURRENT</code>
	 * </p>
	 *
	 * <p>
	 * If the given business object <code>currentObject</code> is not a historical object, but a
	 * current object.
	 * </p>
	 *
	 * @param object
	 *        The business object for which the revision is to be determined.
	 * @return The revision of the business object if it is a historical state or <code>CURRENT</code> for a
	 *         current object.
	 */
	@Label("Revision of an object")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Revision revision(@Mandatory Object object) {
		TLObject version = asTLObject(CALL, object);
		return version == null ? null : version.tRevision();
	}

	/**
	 * Resolves the business object in the given revision.
	 *
	 * @param object
	 *        Business object to be resolved in the given revision
	 * @param revision
	 *        The revision or commit number in which the business object should be displayed. The commit
	 *        number must be &gt;=0 and must exist. Type: Revision or number.
	 * @return The business object in the given revision or <code>null</code> if the business object does not
	 *         exist in the revision or if the current user is not allowed to see it in that revision.
	 */
	@Label("Object in a revision")
	@SideEffectFree
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object inRevision(@Mandatory Object object, @Mandatory Object revision,
			@UsesSecurity boolean withSecurity) {
		if (object == null) {
			return null;
		}
		Object singleRevision = asSingleElement(CALL, revision);
		if (singleRevision == null) {
			throw new TopLogicException(I18NConstants.ERROR_REVISION_ARGUMENT_NULL__EXPR.fill(CALL));
		}
		Revision target = singleRevision instanceof Revision given ? given : revisionForCommit(singleRevision);
		return evalPotentialFlatMap(object, value -> discoverable(version(value, target), withSecurity));
	}

	private static TLObject version(Object value, Revision revision) {
		TLObject object = asTLObject(CALL, value);
		if (object == null || revision == Revision.INITIAL) {
			return null;
		}
		return revision == Revision.CURRENT ? WrapperHistoryUtils.getCurrent(object)
			: WrapperHistoryUtils.getWrapper(revision, object);
	}

	/**
	 * Retrieves the current version for a given business object. If the business object no longer
	 * exists, <code>null</code> is returned.
	 *
	 * @param object
	 *        Business object for which the current version is to be determined.
	 * @return The current version of the business object, or <code>null</code> if the business object does
	 *         not currently exist or if the current user is not allowed to see its current version.
	 */
	@Label("Object in current revision")
	@SideEffectFree
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object inCurrent(@Mandatory Object object, @UsesSecurity boolean withSecurity) {
		return evalPotentialFlatMap(object, value -> discoverable(version(value, Revision.CURRENT), withSecurity));
	}

	/**
	 * Determines the revision in which a business object was created.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$object.createRevision()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>r42</code>
	 * </p>
	 *
	 * <p>
	 * If the given business object <code>object</code> was created in the 47th revision.
	 * </p>
	 *
	 * @param object
	 *        The business object for which the creation revision is to be determined.
	 * @return The revision of the business object in which the business object was created.
	 */
	@Label("Create revision of an object")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Revision createRevision(@Mandatory Object object) {
		TLObject created = asTLObject(CALL, object);
		if (created == null) {
			return null;
		}
		return created.tTransient() ? Revision.CURRENT : LifecycleStorageCreated.createRevision(created.tHandle());
	}

	/**
	 * Syntax
	 *
	 * <pre>$object.modifiedRevision()</pre>
	 *
	 * <p>
	 * Determines the revision in which a business object was last modified.
	 * </p>
	 *
	 * <p>
	 * A modification is a change of any stored attribute value of the object. This includes values
	 * that are not stored in the object's own table row, such as references stored in link tables
	 * and translations of internationalized attributes.
	 * </p>
	 *
	 * <p>
	 * Compositions are handled depending on how their parts are stored:
	 * </p>
	 *
	 * <ul>
	 * <li>Parts stored in a link table (the default): Adding a part to or removing a part from the
	 * composition counts as a modification of the container, a change within a part does not.</li>
	 * <li>Parts that store their container in their own table row: Every change of such a part also
	 * counts as a modification of the container.</li>
	 * </ul>
	 *
	 * <p>
	 * To find the changes of a whole composition subtree, use the function {@link #changeLog},
	 * e.g. <code>$object.changeLog(1, true)</code>.
	 * </p>
	 *
	 * <p>
	 * For each table in which the attributes of the object's type store values, the function
	 * executes an indexed database query. It can be used in table columns, but it is not free:
	 * Prefer it over loading the full change history, but avoid evaluating it needlessly for large
	 * numbers of objects.
	 * </p>
	 *
	 * <p>
	 * <b>Notes for Java developers</b>
	 * </p>
	 *
	 * <p>
	 * The Java entry point for this computation is
	 * <code>com.top_logic.element.changelog.LastChangeRevision#of(TLObject)</code>. In contrast,
	 * <code>TLObject#tLastModificationDate()</code>, <code>TLObject#tLastModificationTime()</code>,
	 * <code>TLObject#tLastModifier()</code> and the life-cycle attribute <code>modified</code> only
	 * reflect changes of the object's own table row.
	 * </p>
	 *
	 * @param object
	 *        The realm object for which the change revision is to be determined.
	 * @return The revision in which the object was changed the last time.
	 */
	@Label("Last change revision of an object")
	@SideEffectFree
	@Unfiltered
	@CallDependent(CallProperties.ConstantForNull.class)
	public static Revision modifiedRevision(@Mandatory Object object) {
		TLObject modified = asTLObject(CALL, object);
		return modified == null ? null : LastChangeRevision.of(modified);
	}

	/**
	 * Returns the current revision <code>CURRENT</code>
	 *
	 * <p>
	 * No parameters.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$object.revision() == currentRevision()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code> If the given object <code>$currentObject</code> is a current
	 * object, <code>false</code> if it is a historical object.
	 * </p>
	 *
	 * @return The current revision. Current objects are in this revision.
	 */
	@Label("Current revision")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Revision currentRevision() {
		return Revision.CURRENT;
	}

	/**
	 * Returns the base revision of the current session. This is the revision on which the current
	 * session is based and which defines the state of all objects at the start of the current
	 * interaction/transaction.
	 *
	 * <p>
	 * This function has no parameters.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>sessionRevision()</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <table>
	 * <thead>
	 * <tr><th>Revision</th> <th>Revision date</th> <th>Author</th>
	 * </tr>
	 * </thead>
	 * <tbody>
	 * <tr><td>32</td> <td>29.09.2025, 10:40:15</td> <td>Great, Administrator</td>
	 * </tr>
	 * </tbody>
	 * </table>
	 *
	 * <p>
	 * Returns the base revision of the current session.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>{
	 *     // Assuming $order has the status “Processing” in the base revision.
	 *     // The status is changed in the current transaction.
	 *     $order.set(`xxx:xxx#status`, "Canceled");
	 *
	 *     currentStatus = $order.get(`xxx:xxx#status`);
	 *     previousStatus = $order.inRevision(sessionRevision()).get(`xxx:xxx#status`);
	 *
	 *    "Before: " + $previousStatus + ", After: " + $currentStatus
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <p>
	 * <code>Before: Processing, After: Canceled</code>
	 * </p>
	 *
	 * @return The revision on which the current session is based and which defines the initial state of the
	 *         objects in this session.
	 */
	@Label("Revision of the session")
	@SideEffectFree
	@Unfiltered
	public static Revision sessionRevision() {
		return HistoryUtils.getSessionRevision();
	}

	/**
	 * The function tests if the given business objects are the same, regardless of their version.
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>{
	 * $businessObject = ... ;
	 * $businessObject.inRevision(revisionOfCommit(42)).equalsUnversioned($businessObject.inCurrent());
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>TRUE</code>
	 * </p>
	 *
	 * <p>
	 * A business object in CURRENT is compared with revision 42 of this business object. These are
	 * equal.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>{
	 * $businessObject = ... ;
	 * $r42 = revisionOfCommit(42);
	 * $r666 = revisionOfCommit(666);
	 * $businessObject.inRevision($r666).equalsUnversioned($businessObject.inRevision($r42));
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>TRUE</code>
	 * </p>
	 *
	 * <p>
	 * Here the same business object is compared in different historical states. These are equal.
	 * </p>
	 *
	 * @param object1
	 *        First business object for comparison
	 * @param object2
	 *        Second business object for comparison
	 * @return <code>TRUE</code> if the two business objects represent the same object, even if they are in
	 *         different revisions, <code>FALSE</code> otherwise.
	 */
	@Label("Unversioned equality of subject objects")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static boolean equalsUnversioned(@Mandatory Object object1, @Mandatory Object object2) {
		return WrapperHistoryUtils.equalsUnversioned(asTLObject(CALL, object1), asTLObject(CALL, object2));
	}

	/**
	 * Returns the list of changes (<code>tl.changelog:ChangeSet</code>) affecting the given business
	 * object.
	 *
	 * <p>
	 * When <code>includeSubtree</code> is set (the default), changes to objects that were in the
	 * composition subtree of the given object at the time of the change are also included. When set
	 * to <code>false</code>, only changes to the object itself are returned.
	 * </p>
	 *
	 * <p>
	 * When <code>object</code> is omitted or <code>null</code>, the global application change log is
	 * returned (no subtree filter). In that case, <code>maxEntries</code> should typically be used
	 * to keep the result size manageable.
	 * </p>
	 *
	 * <p>
	 * The optional <code>startRev</code> and <code>stopRev</code> parameters narrow the analyzed
	 * revision range. Each may be passed as either a revision object or as a numeric commit number.
	 * By default the entire history (from revision <code>1</code> up to the latest revision) is
	 * analyzed.
	 * </p>
	 *
	 * <p>
	 * The optional <code>author</code> parameter restricts the result to changes committed by the
	 * given account.
	 * </p>
	 *
	 * <p>
	 * The optional <code>includeTechnical</code> flag controls whether change sets that represent a
	 * purely technical change (one that does not reflect in the model) are also reported.
	 * </p>
	 *
	 * <p>
	 * The optional <code>excludedModules</code> parameter is a collection of modules whose changes
	 * must not be regarded. Each element may be either a <code>TLModule</code> reference or a module
	 * name as a string.
	 * </p>
	 *
	 * <p>
	 * An old or new value that can no longer be read, e.g. a stored script referencing a type that
	 * has been deleted since, is replaced by a marker, whose label contains the reason. All other
	 * values and changes are returned as usual.
	 * </p>
	 *
	 * <p>
	 * <b>Access rights</b>
	 * </p>
	 *
	 * <p>
	 * The change log is not filtered by access rights: it contains the attribute values of every
	 * changed object.
	 * </p>
	 *
	 * <p>
	 * To show changes to a user who may not call the function, an application calls
	 * <code>changeLog</code> in a privileged function of the configured TL-Script functions and
	 * restricts every commit with <code>changeSetRestrict</code> to what the user may see. A commit
	 * with changes the user may not see is marked as incomplete
	 * (<code>tl.changelog:ChangeSet#incomplete</code>) and cannot be reverted. The engine ships such
	 * a function for the view "My latest changes":
	 * </p>
	 *
	 * <pre>&lt;privileged-script name="changeLogOfCurrentUser"
	 *     command-group="Read"
	 *     security-object="currentUser()"
	 * &gt;
	 *     &lt;parameters&gt;
	 *         &lt;parameter name="maxEntries"/&gt;
	 *     &lt;/parameters&gt;
	 *     &lt;implementation&gt;changeLog(null, $maxEntries, true, null, null, currentUser())
	 *         .map(cs -&gt; changeSetRestrict($cs, currentUser()))&lt;/implementation&gt;
	 * &lt;/privileged-script&gt;</pre>
	 *
	 * <p>
	 * The check is the right to read the own account, which every user holds. A call
	 * <code>changeLogOfCurrentUser(30)</code> returns the 30 latest commits of the current user,
	 * restricted to what the user may see.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>$project.changeLog()</pre>
	 *
	 * <p>
	 * Returns every change to the project and to every contained sub-object.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>$project.changeLog(10, false)</pre>
	 *
	 * <p>
	 * Returns the ten most recent changes made directly to the project object (without sub-objects).
	 * </p>
	 *
	 * <p>
	 * <b>Example 3</b>
	 * </p>
	 *
	 * <pre>changeLog(null, 50)</pre>
	 *
	 * <p>
	 * Returns the 50 most recent changes of the entire application, with no subtree restriction.
	 * </p>
	 *
	 * <p>
	 * <b>Example 4</b>
	 * </p>
	 *
	 * <pre>changeLog(author: $account, includeTechnical: true)</pre>
	 *
	 * <p>
	 * Returns all changes (including purely technical ones) committed by the given account.
	 * </p>
	 *
	 * <p>
	 * <b>Example 5</b>
	 * </p>
	 *
	 * <pre>$project.changeLog(0, true, 1000, 2000)</pre>
	 *
	 * <p>
	 * Returns all changes to the project (including its subtree) committed between revisions 1000
	 * and 2000.
	 * </p>
	 *
	 * <p>
	 * <b>Example 6</b>
	 * </p>
	 *
	 * <pre>changeLog(excludedModules: [`tl.accounts`, "tl.legacy"])</pre>
	 *
	 * <p>
	 * Returns the global change log without any changes from the modules <code>tl.accounts</code>
	 * and <code>tl.legacy</code>.
	 * </p>
	 *
	 * @param object
	 *        The business object whose change history shall be returned. Passing <code>null</code> or
	 *        omitting the argument returns the global application change log.
	 * @param maxEntries
	 *        Limits the number of returned entries, newest first. A value less than or equal to 0 means
	 *        unlimited. Type: Integer.
	 * @param includeSubtree
	 *        Whether the entire composition subtree is considered (<code>true</code>) or only the object
	 *        itself (<code>false</code>). Type: Boolean.
	 * @param startRev
	 *        First revision to analyze. Either a revision object or a commit number. Type: Revision or
	 *        Integer. Default: 1 (initial revision).
	 * @param stopRev
	 *        Last revision to analyze. Either a revision object or a commit number. Type: Revision or
	 *        Integer. Default: latest revision.
	 * @param author
	 *        Restricts the result to changes committed by the given account. Type:
	 *        <code>tl.accounts:Person</code> or business object with <code>account</code> reference.
	 *        Default: null (no author filter).
	 * @param includeTechnical
	 *        Whether change sets that represent a purely technical change (with no effect on the model) are
	 *        also reported.
	 * @param excludedModules
	 *        Modules whose changes must not be regarded. Each element may be either a <code>TLModule</code>
	 *        reference or a module name as a string. Type: Collection of <code>TLModule</code> or string.
	 *        Default: empty.
	 * @return The list of changes in ascending revision order.
	 */
	@Label("Change history of an object")
	@SideEffectFree
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@Unfiltered
	@ResultType("tl.changelog:ChangeSet")
	public static Collection<ChangeSet> changeLog(Object object, @IntDefault(0) Object maxEntries,
			@BooleanDefault(true) Object includeSubtree, Object startRev, Object stopRev, Object author,
			boolean includeTechnical, Object excludedModules, @UsesSecurity boolean withSecurity) {
		TLObject root = asTLObject(CALL, object);
		KnowledgeBase kb = root != null ? root.tKnowledgeBase() : PersistencyLayer.getKnowledgeBase();
		Revision start = asRevision(kb, startRev);
		Revision stop = asRevision(kb, stopRev);
		TLObject committer = asTLObject(CALL, author);
		Person person = asAccount(committer, withSecurity);
		if (committer != null && person == null) {
			// The author has no account, or none the user may know: there are no changes to show.
			return Collections.emptyList();
		}
		Set<String> excluded = asModuleNames(excludedModules);

		ChangeLogBuilder builder = new ChangeLogBuilder(kb, ModelService.getApplicationModel());
		if (root != null) {
			builder.setFilter(new SubtreeFilter(root, includeSubtree == null || asBoolean(includeSubtree)));
		}
		int limit = asInt(CALL, maxEntries);
		if (limit > 0) {
			builder.setNumberEntries(limit);
		}
		if (start != null) {
			builder.setStartRev(start);
		}
		if (stop != null) {
			builder.setStopRev(stop);
		}
		if (person != null) {
			builder.setAuthor(person);
		}
		builder.setIncludeTechnical(includeTechnical);
		if (!excluded.isEmpty()) {
			builder.setExcludedModules(excluded);
		}
		return builder.build();
	}

	/**
	 * The account of the given author, which is either the account itself, or an object with a reference
	 * {@link #ACCOUNT_REFERENCE} to it.
	 */
	private static Person asAccount(TLObject author, boolean withSecurity) {
		if (author == null || author instanceof Person) {
			return (Person) author;
		}
		TLStructuredTypePart reference = author.tType().getPart(ACCOUNT_REFERENCE);
		if (reference == null) {
			throw new TopLogicException(ERROR_UNEXPECTED_TYPE__EXPECTED_VAL_EXPR.fill(Person.class, author, CALL));
		}
		return asTLObject(Person.class, CALL, AccessLike.lookupValue(author, reference, withSecurity));
	}

	private static Revision asRevision(KnowledgeBase kb, Object value) {
		Object single = asSingleElement(CALL, value);
		if (single == null || single instanceof Revision) {
			return (Revision) single;
		}
		return kb.getHistoryManager().getRevision(asLong(CALL, single));
	}

	private static Set<String> asModuleNames(Object value) {
		Set<String> result = new LinkedHashSet<>();
		for (Object element : asCollection(value)) {
			if (element instanceof TLModule module) {
				result.add(module.getName());
			} else if (element instanceof CharSequence) {
				result.add(element.toString());
			} else if (element != null) {
				throw new TopLogicException(
					ERROR_UNEXPECTED_TYPE__EXPECTED_VAL_EXPR.fill(TLModule.class, element, CALL));
			}
		}
		return result;
	}

	/**
	 * Reverts the given changes (<code>tl.changelog:ChangeSet</code>) inside the caller's active
	 * transaction. The order of the entries in the given list is irrelevant: the function sorts them
	 * internally by revision in descending order and reverts the youngest change first.
	 *
	 * <p>
	 * <b>The function does not open or commit a transaction itself.</b> The surrounding script is
	 * responsible for commit and rollback handling.
	 * </p>
	 *
	 * <p>
	 * An object whose deletion is reverted gets its recorded state, including the objects and values
	 * that were produced when it was created originally; the initializers
	 * (<code>&lt;object-initializers&gt;</code>) of its type do not run for it again. Objects the
	 * script creates itself in the same transaction are initialized as usual.
	 * </p>
	 *
	 * <p>
	 * The returned list contains the problems (resource keys) that were raised during the revert. An
	 * empty list means every revert ran without conflict.
	 * </p>
	 *
	 * <p>
	 * A change set that is marked as incomplete (<code>tl.changelog:ChangeSet#incomplete</code>),
	 * because <code>changeSetRestrict</code> removed changes the user may not see from it, or
	 * because its changes cannot be read, is not reverted: the function fails with an error, and
	 * none of the given changes is reverted.
	 * </p>
	 *
	 * <p>
	 * If a value to restore can no longer be read, e.g. a stored script referencing a type that has
	 * been deleted since, the function fails with an error naming the object, the attribute and the
	 * reason, and none of the given changes is reverted. If only the value to replace cannot be
	 * read, the old value is restored and a problem is returned.
	 * </p>
	 *
	 * <p>
	 * When the script is evaluated with security checks (e.g. in an API endpoint, an agent tool or
	 * the user interface), the current user must be allowed to perform every change of the revert:
	 * to modify each changed attribute of a changed object, to delete an object whose creation is
	 * reverted, and to create an object whose deletion is reverted in its former container. The
	 * creation or deletion of a part whose container is created or deleted by the same change is
	 * decided by the right on the container. If a right is missing, the function fails with an error
	 * naming the object, and none of the given changes is reverted. Without security checks (e.g. in
	 * the configuration or a system context), no rights are checked.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>revertChanges($project.changeLog())</pre>
	 *
	 * <p>
	 * Restores a project and all its sub-objects to the state they had before the first recorded
	 * change in the log. The surrounding script must commit the transaction afterwards.
	 * </p>
	 *
	 * @param changes
	 *        The changes to be undone. May also be a single <code>ChangeSet</code>. Type: List of
	 *        <code>tl.changelog:ChangeSet</code>.
	 * @return List of problems raised during the revert; empty when all reverts ran cleanly.
	 */
	@Label("Revert changes")
	@Effect(SideEffect.DATABASE)
	@Unfiltered
	public static List<ResKey> revertChanges(@Mandatory Object changes, @UsesSecurity boolean withSecurity) {
		List<ChangeSet> reverted = asCollection(changes).stream()
			.filter(ChangeSet.class::isInstance)
			.map(ChangeSet.class::cast)
			.toList();
		if (reverted.isEmpty()) {
			return Collections.emptyList();
		}
		if (withSecurity) {
			for (ChangeSet change : reverted) {
				ChangeSetReverter.checkWritable(change, TLContext.currentUser());
			}
		}
		return ChangeSetReverter.revertAll(reverted);
	}

}
