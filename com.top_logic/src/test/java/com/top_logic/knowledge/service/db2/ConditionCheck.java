/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import com.top_logic.basic.db.sql.SQLBinaryExpression;
import com.top_logic.basic.db.sql.SQLBoolean;
import com.top_logic.basic.db.sql.SQLCase;
import com.top_logic.basic.db.sql.SQLColumnDefinition;
import com.top_logic.basic.db.sql.SQLCopy;
import com.top_logic.basic.db.sql.SQLExists;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLFun;
import com.top_logic.basic.db.sql.SQLFunction;
import com.top_logic.basic.db.sql.SQLInSet;
import com.top_logic.basic.db.sql.SQLInSetSelect;
import com.top_logic.basic.db.sql.SQLIsNull;
import com.top_logic.basic.db.sql.SQLJoin;
import com.top_logic.basic.db.sql.SQLLike;
import com.top_logic.basic.db.sql.SQLNot;
import com.top_logic.basic.db.sql.SQLOp;
import com.top_logic.basic.db.sql.SQLOrder;
import com.top_logic.basic.db.sql.SQLPart;
import com.top_logic.basic.db.sql.SQLSelect;

/**
 * Checks that conditions and values are not mixed up in an SQL statement.
 * 
 * <p>
 * Some databases accept a boolean value (a parameter, a literal or a column) as condition and the
 * result of a condition as value, but MSSQL and Oracle do not.
 * </p>
 */
public class ConditionCheck extends SQLCopy {

	private final String _source;

	private ConditionCheck(String source) {
		_source = source;
	}

	/**
	 * Checks the given statement.
	 * 
	 * @param sql
	 *        The statement to check.
	 * @param source
	 *        Description of the statement for the error message.
	 */
	public static void check(SQLPart sql, String source) {
		sql.visit(new ConditionCheck(source), null);
	}

	private void assertCondition(SQLExpression expr) {
		if (!isCondition(expr)) {
			throw new AssertionError(
				"A value of type " + expr.getClass().getSimpleName() + " is used as condition: " + _source);
		}
	}

	private void assertValue(SQLExpression expr) {
		if (isCondition(expr)) {
			throw new AssertionError(
				"A condition of type " + expr.getClass().getSimpleName() + " is used as value: " + _source);
		}
	}

	private static boolean isCondition(SQLExpression expr) {
		if (expr instanceof SQLBinaryExpression binary) {
			switch (binary.getOp()) {
				case add:
				case sub:
				case mul:
				case div:
					return false;
				default:
					return true;
			}
		}
		return expr instanceof SQLBoolean || expr instanceof SQLNot || expr instanceof SQLIsNull
			|| expr instanceof SQLInSet || expr instanceof SQLInSetSelect || expr instanceof SQLExists
			|| expr instanceof SQLLike;
	}

	@Override
	public SQLPart visitSQLSelect(SQLSelect sql, Void arg) {
		assertCondition(sql.getWhere());
		return super.visitSQLSelect(sql, arg);
	}

	@Override
	public SQLPart visitSQLJoin(SQLJoin sql, Void arg) {
		assertCondition(sql.getCondition());
		return super.visitSQLJoin(sql, arg);
	}

	@Override
	public SQLPart visitSQLCase(SQLCase sql, Void arg) {
		assertCondition(sql.getCondition());
		assertValue(sql.getThen());
		assertValue(sql.getElse());
		return super.visitSQLCase(sql, arg);
	}

	@Override
	public SQLPart visitSQLNot(SQLNot sql, Void arg) {
		assertCondition(sql.getExpr());
		return super.visitSQLNot(sql, arg);
	}

	@Override
	public SQLPart visitSQLBinaryExpression(SQLBinaryExpression sql, Void arg) {
		if (sql.getOp() == SQLOp.and || sql.getOp() == SQLOp.or) {
			assertCondition(sql.getLeftExpr());
			assertCondition(sql.getRightExpr());
		} else {
			assertValue(sql.getLeftExpr());
			assertValue(sql.getRightExpr());
		}
		return super.visitSQLBinaryExpression(sql, arg);
	}

	@Override
	public SQLPart visitSQLFunction(SQLFunction sql, Void arg) {
		if (sql.getFun() == SQLFun.isTrue) {
			sql.getArguments().forEach(this::assertCondition);
		} else {
			sql.getArguments().forEach(this::assertValue);
		}
		return super.visitSQLFunction(sql, arg);
	}

	@Override
	public SQLPart visitSQLIsNull(SQLIsNull sql, Void arg) {
		assertValue(sql.getExpr());
		return super.visitSQLIsNull(sql, arg);
	}

	@Override
	public SQLPart visitSQLInSet(SQLInSet sql, Void arg) {
		assertValue(sql.getExpr());
		return super.visitSQLInSet(sql, arg);
	}

	@Override
	public SQLPart visitSQLColumnDefinition(SQLColumnDefinition sql, Void arg) {
		assertValue(sql.getExpr());
		return super.visitSQLColumnDefinition(sql, arg);
	}

	@Override
	public SQLPart visitSQLOrder(SQLOrder sql, Void arg) {
		assertValue(sql.getExpr());
		return super.visitSQLOrder(sql, arg);
	}

}
