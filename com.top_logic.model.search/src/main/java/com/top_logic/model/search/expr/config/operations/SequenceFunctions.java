/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.sql.SQLException;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.structured.util.SequenceIdGenerator;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.RowLevelLockingSequenceManager;
import com.top_logic.knowledge.service.db2.SequenceManager;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.arithmetic.I18NConstants;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions generating unique numbers.
 */
@ScriptPrefix("")
public class SequenceFunctions extends TLScriptFunctions {

	private static final SequenceManager SEQUENCE_MANAGER = new RowLevelLockingSequenceManager();

	/** Number of attempts to increment a sequence that is concurrently modified. */
	private static final int RETRY_COUNT = 3;

	private static final String NEXT_ID_PREFIX = "nextId";

	/**
	 * Creates a new unique number in the sequence with the given name. The return value is an
	 * integer. Multiple calls with the same sequence name will generate different sequential
	 * numbers. Calls with different sequence names can generate the same number.
	 *
	 * <p>
	 * Multiple arguments can be passed. In this case, all arguments are concatenated into one
	 * sequence name. If an argument is not a string, it is converted to a string. If an argument is
	 * a business object, its internal technical ID is used to serve as the sequence name. This can
	 * be used to generate a sequence of sequential numbers for a given compartment object.
	 * </p>
	 *
	 * <p>
	 * The function may only be called in a transaction context.
	 * </p>
	 *
	 * <p>
	 * <b>A sequence</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.set(`my.module:MyClass#name`, "A" + nextId("Seq1"));
	 *    b = new(`my.module:MyClass`);
	 *    $b.set(`my.module:MyClass#name`, "B" + nextId("Seq1"));
	 *    list($a, $b);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of objects with the following names: [A1, B2]
	 * </p>
	 *
	 * <p>
	 * <b>Multiple sequences</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.set(`my.module:MyClass#name`, "A" + nextId("Seq1"));
	 *    b = new(`my.module:MyClass`);
	 *    $b.set(`my.module:MyClass#name`, "B" + nextId("Seq1"));
	 *    c = new(`my.module:MyClass`);
	 *    $c.set(`my.module:MyClass#name`, "C" + nextId("Seq2"));
	 *    list($a, $b, $c);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of objects with the following names: [A1, B2, C1]
	 * </p>
	 *
	 * <p>
	 * Here, the object <code>c</code> is assigned the number <code>1</code>, because the ID was
	 * generated with a different sequence than <code>a</code> and <code>b</code>.
	 * </p>
	 *
	 * @param sequence
	 *        Name of the sequence. Can also be specified in several parameters that are concatenated. Type:
	 *        String.
	 * @return An integer from the named sequence.
	 */
	@Label("ID generation")
	@Effect(SideEffect.DATABASE)
	public static Double nextId(EvalContext definitions, Object... sequence) {
		StringBuilder sequenceName = new StringBuilder(NEXT_ID_PREFIX);
		for (Object part : sequence) {
			SequenceIdGenerator.addNames(sequenceName, part);
		}
		CommitContext context = KBUtils.getCurrentContext(definitions.getKnowledgeBase());
		if (context == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_TRANSACTION__EXPR.fill(CALL));
		}
		try {
			return toNumber(nextNumber(context.getConnection(), sequenceName.toString()));
		} catch (SQLException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_FAILED_TO_GENERATE_ID__EXPR_MSG.fill(CALL, ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	/**
	 * Generates the next consecutive number from a sequence. The sequence is uniquely identified by
	 * the combination of:
	 *
	 * <ol>
	 * <li>Sequence identifier (mandatory field): Defines the base sequence (e.g. "invoice" for
	 * invoice numbers)</li>
	 * <li>Optional context: Enables the creation of separate counting sequences. Each unique context
	 * combination leads to a separate, independent sequence.</li>
	 * </ol>
	 *
	 * <p>
	 * A separate sequence is automatically created for each new combination of sequence identifier
	 * and context, starting at 1. Existing sequences are incremented by 1 each time they are called.
	 * </p>
	 *
	 * <p>
	 * The sequences are also retained across sessions. The consecutive numbers are managed centrally
	 * in the database.
	 * </p>
	 *
	 * <pre>generateSequenceId("invoice", null)</pre>
	 *
	 * <p>
	 * <b>Output: </b>A sequence number for all invoices, starts at 1 and increments by 1 with each
	 * call (1, 2, 3, 4, ...)
	 * </p>
	 *
	 * <pre>generateSequenceId("invoice", $productA)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A sequence number for invoices of product A, starts at 1 and increments by 1
	 * with each call (1, 2, 3, 4, ...)
	 * </p>
	 *
	 * @param sequence
	 *        The sequence identifier that forms the basis for the sequence. Type: String.
	 * @param context
	 *        An optional context parameter that creates separate sequences. Can be: String/primitive values
	 *        - Specialized objects (uses their ID) - Collections (all elements are combined)
	 * @return Returns the next number in the sequence. The first time a new sequence is used, 1 is returned.
	 */
	@Label("Create sequence ID")
	@Effect(SideEffect.DATABASE)
	public static Double generateSequenceId(@Mandatory Object sequence, Object context) {
		String sequenceId = asString(sequence);
		if (sequenceId.isEmpty()) {
			return null;
		}
		try {
			return toNumber(nextNumber(commitConnection(), SequenceIdGenerator.sequenceName(sequenceId, context)));
		} catch (SQLException ex) {
			return null;
		}
	}

	/**
	 * Resets a sequence to a specific value. The sequence is uniquely identified by the combination
	 * of:
	 *
	 * <ol>
	 * <li>Sequence identifier (mandatory field): Defines the base sequence (e.g. "invoice" for
	 * invoice numbers)</li>
	 * <li>Optional context: An additional value that further subdivides the sequence. A separate
	 * sequence is used for each different context value.</li>
	 * </ol>
	 *
	 * <p>
	 * The next call to <code>generateSequenceId</code> for this sequence will return the specified
	 * value.
	 * </p>
	 *
	 * <pre>resetSequence($existingSequence)</pre>
	 *
	 * <p>
	 * <b>Output:</b> true - Sequence <code>$existingSequence</code> is reset to 1
	 * </p>
	 *
	 * <pre>resetSequence("slot", $parking, 100)
	 * generateSequenceId("slot", $parking)</pre>
	 *
	 * <p>
	 * <b>Output:</b> A sequence for the parking spaces of the parking garage is reset to 100. The
	 * following <code>generateSequenceId</code> call returns 100.
	 * </p>
	 *
	 * @param sequence
	 *        The sequence identifier of the sequence to be reset. Type: String.
	 * @param context
	 *        An optional context parameter that creates separate sequences. Can be: - String/primitive
	 *        values - Specialized objects (uses their ID) - Collections (all elements are combined)
	 * @param newValue
	 *        The new value to which the sequence is to be set. The next call to
	 *        <code>generateSequenceId</code> will return this value. Type: Number. Default: 1.
	 * @return Returns true if the sequence reset was successful. If the sequence was not found or an error
	 *         occurred, false is returned.
	 */
	@Label("Resetting a sequence")
	@Effect(SideEffect.DATABASE)
	public static Boolean resetSequence(@Mandatory Object sequence, Object context, Object newValue) {
		String sequenceId = asString(sequence);
		if (sequenceId.isEmpty()) {
			return null;
		}
		long lastValue = newValue == null ? 0L : asLong(CALL, newValue) - 1;
		try {
			return RowLevelLockingSequenceManager.resetSequence(commitConnection(),
				SequenceIdGenerator.sequenceName(sequenceId, context), lastValue);
		} catch (SQLException ex) {
			return false;
		}
	}

	private static long nextNumber(PooledConnection connection, String sequenceName) throws SQLException {
		return SEQUENCE_MANAGER.nextSequenceNumber(connection.getSQLDialect(), connection, RETRY_COUNT, sequenceName);
	}

	private static PooledConnection commitConnection() {
		return ((CommitHandler) PersistencyLayer.getKnowledgeBase()).createCommitContext().getConnection();
	}

}
