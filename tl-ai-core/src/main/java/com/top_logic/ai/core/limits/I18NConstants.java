/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;

/**
 * I18N constants for the run limits.
 *
 * <p>
 * What a user is told when their run does not start, or stops early, because a ceiling this
 * installation set was reached. Written for the person in front of the chat: they say what happened
 * and what to do next. A token or run count is never named - it is an administrator's setting in a
 * unit the user cannot relate to, and quoting it invites an argument about a number they cannot
 * change. The user's own money budget is the exception: an amount of money is a figure every user reads,
 * and "12,40 € of 15,00 €" says at once how far over it they are.
 * </p>
 *
 * @see RunLimits
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Refusal shown when the installation is carrying as many runs as it may.
	 *
	 * @en Too many agent runs are in progress right now. Please try again in a moment.
	 * @de Es laufen derzeit zu viele Agentenläufe. Bitte versuchen Sie es in einem Moment erneut.
	 */
	public static ResKey TOO_MANY_RUNS_IN_PROGRESS;

	/**
	 * Refusal shown when the acting account already has as many runs going as it may.
	 *
	 * @en You already have {0} agent runs in progress. Please wait for one of them to finish.
	 * @de Sie haben bereits {0} Agentenläufe in Bearbeitung. Bitte warten Sie, bis einer davon
	 *     abgeschlossen ist.
	 */
	public static ResKey1 TOO_MANY_RUNS_FOR_ACCOUNT__COUNT;

	/**
	 * Refusal shown when the acting account has spent its token budget for the window.
	 *
	 * @en Your agent budget for the last {0} hours is used up. It frees up again as those hours
	 *     pass; an administrator can raise it.
	 * @de Ihr Agenten-Budget für die letzten {0} Stunden ist aufgebraucht. Es wird wieder frei,
	 *     sobald diese Stunden vergangen sind; ein Administrator kann es erhöhen.
	 */
	public static ResKey1 TOKEN_BUDGET_SPENT__HOURS;

	/**
	 * Notice appended to the answer of a run that stopped because the budget ran out while it was
	 * working.
	 *
	 * @en The answer is incomplete: your agent budget for the last {0} hours ran out while this
	 *     run was working.
	 * @de Die Antwort ist unvollständig: Ihr Agenten-Budget für die letzten {0} Stunden war
	 *     während dieses Laufs aufgebraucht.
	 */
	public static ResKey1 RUN_STOPPED_BUDGET_SPENT__HOURS;

	/**
	 * Refusal shown when the acting account has spent its money budget for the window.
	 *
	 * <p>
	 * {0} is the spent amount, {1} the budget, both already formatted in the user's language;
	 * {2} is the window in hours.
	 * </p>
	 *
	 * @en Budget used up: {0} of {1} in the last {2} hours. It frees up again as those hours pass;
	 *     an administrator can raise it.
	 * @de Budget aufgebraucht: {0} von {1} in den letzten {2} Stunden. Es wird wieder frei, sobald
	 *     diese Stunden vergangen sind; ein Administrator kann es erhöhen.
	 */
	public static ResKey3 MONEY_BUDGET_SPENT__SPENT_BUDGET_HOURS;

	/**
	 * Notice appended to the answer of a run that stopped because the money budget ran out while it
	 * was working.
	 *
	 * <p>
	 * {0} is the spent amount, {1} the budget, both already formatted in the user's language;
	 * {2} is the window in hours.
	 * </p>
	 *
	 * @en The answer is incomplete. Budget used up: {0} of {1} in the last {2} hours.
	 * @de Die Antwort ist unvollständig. Budget aufgebraucht: {0} von {1} in den letzten {2}
	 *     Stunden.
	 */
	public static ResKey3 RUN_STOPPED_MONEY_BUDGET_SPENT__SPENT_BUDGET_HOURS;

	/**
	 * Refusal shown when a limit on the user's own usage is spent.
	 *
	 * <p>
	 * {0} is what the limit is for: all agents, this agent, a model, or this agent with a model. {1}
	 * is the {@link UsageLimit#window() window} of the limit.
	 * </p>
	 *
	 * @see #SCOPE_ALL
	 * @see #SCOPE_AGENT
	 * @see #SCOPE_MODEL__MODEL
	 * @see #SCOPE_AGENT_MODEL__MODEL
	 *
	 * @en Your budget is used up (for: {0}; period: {1}). An administrator can raise it.
	 * @de Ihr Budget ist aufgebraucht (für: {0}; Zeitraum: {1}). Ein Administrator kann es erhöhen.
	 */
	public static ResKey2 OWN_LIMIT_SPENT__SCOPE_WINDOW;

	/**
	 * Refusal shown when a limit on the money the user may spend is spent.
	 *
	 * <p>
	 * {0} is what the limit is for, {1} its {@link UsageLimit#window() window}, {2} is the spent amount, {3} the
	 * ceiling, both already formatted in the user's language.
	 * </p>
	 *
	 * @en Your budget is used up: {2} of {3} (for: {0}; period: {1}). An administrator can raise it.
	 * @de Ihr Budget ist aufgebraucht: {2} von {3} (für: {0}; Zeitraum: {1}). Ein Administrator kann es
	 *     erhöhen.
	 */
	public static ResKey4 OWN_MONEY_LIMIT_SPENT__SCOPE_WINDOW_SPENT_LIMIT;

	/**
	 * Refusal shown when a limit that several accounts share is spent. It names no amount: the user
	 * did not spend it.
	 *
	 * <p>
	 * {0} is what the limit is for, {1} its {@link UsageLimit#window() window}.
	 * </p>
	 *
	 * @en The budget all users share is used up (for: {0}; period: {1}). An administrator can raise it.
	 * @de Das gemeinsame Budget aller Benutzer ist aufgebraucht (für: {0}; Zeitraum: {1}). Ein
	 *     Administrator kann es erhöhen.
	 */
	public static ResKey2 SHARED_LIMIT_SPENT__SCOPE_WINDOW;

	/**
	 * Notice appended to the answer of a run that stopped because a limit on the user's own usage ran
	 * out while it was working.
	 *
	 * <p>
	 * {0} is what the limit is for, {1} its {@link UsageLimit#window() window}.
	 * </p>
	 *
	 * @en The answer is incomplete: your budget is used up (for: {0}; period: {1}).
	 * @de Die Antwort ist unvollständig: Ihr Budget ist aufgebraucht (für: {0}; Zeitraum: {1}).
	 */
	public static ResKey2 RUN_STOPPED_OWN_LIMIT_SPENT__SCOPE_WINDOW;

	/**
	 * Notice appended to the answer of a run that stopped because a limit on the money the user may
	 * spend ran out while it was working.
	 *
	 * <p>
	 * {0} is what the limit is for, {1} its {@link UsageLimit#window() window}, {2} is the spent
	 * amount, {3} the ceiling, both already formatted in the user's language.
	 * </p>
	 *
	 * @en The answer is incomplete: your budget is used up: {2} of {3} (for: {0}; period: {1}).
	 * @de Die Antwort ist unvollständig: Ihr Budget ist aufgebraucht: {2} von {3} (für: {0}; Zeitraum: {1}).
	 */
	public static ResKey4 RUN_STOPPED_OWN_MONEY_LIMIT_SPENT__SCOPE_WINDOW_SPENT_LIMIT;

	/**
	 * Notice appended to the answer of a run that stopped because a limit that several accounts share
	 * ran out while it was working.
	 *
	 * <p>
	 * {0} is what the limit is for, {1} its {@link UsageLimit#window() window}.
	 * </p>
	 *
	 * @en The answer is incomplete: the budget all users share is used up (for: {0}; period: {1}).
	 * @de Die Antwort ist unvollständig: Das gemeinsame Budget aller Benutzer ist aufgebraucht
	 *     (für: {0}; Zeitraum: {1}).
	 */
	public static ResKey2 RUN_STOPPED_SHARED_LIMIT_SPENT__SCOPE_WINDOW;

	/**
	 * What a limit on every agent and model is for, inserted into the sentences about a spent limit.
	 *
	 * @en All agents
	 * @de Alle Agenten
	 */
	public static ResKey SCOPE_ALL;

	/**
	 * What a limit on one agent is for, inserted into the sentences about a spent limit. The user
	 * knows which agent answers; its technical name says nothing to them.
	 *
	 * @en This agent
	 * @de Dieser Agent
	 */
	public static ResKey SCOPE_AGENT;

	/**
	 * What a limit on one model is for, inserted into the sentences about a spent limit. {0} is the
	 * name of the model.
	 *
	 * @en The model {0}
	 * @de Das Modell {0}
	 */
	public static ResKey1 SCOPE_MODEL__MODEL;

	/**
	 * What a limit on one agent with one model is for, inserted into the sentences about a spent
	 * limit. {0} is the name of the model.
	 *
	 * @en This agent with the model {0}
	 * @de Dieser Agent mit dem Modell {0}
	 */
	public static ResKey1 SCOPE_AGENT_MODEL__MODEL;

	/**
	 * The window of a limit that counts the last hours, inserted into the sentences about a spent limit.
	 *
	 * @en The last {0} hours
	 * @de Die letzten {0} Stunden
	 */
	public static ResKey1 WINDOW_HOURS__HOURS;

	/**
	 * The window of a limit that counts the calendar day, inserted into the sentences about a spent limit.
	 *
	 * @en Today
	 * @de Heute
	 */
	public static ResKey WINDOW_DAY;

	/**
	 * The window of a limit that counts the calendar month, inserted into the sentences about a spent limit.
	 *
	 * @en This month
	 * @de Dieser Monat
	 */
	public static ResKey WINDOW_MONTH;

	/**
	 * Shown at the tokens of a limit in the configuration.
	 *
	 * @en A limit needs a ceiling: give tokens, money, or both.
	 * @de Ein Limit braucht eine Obergrenze: Geben Sie Token, Geld oder beides an.
	 */
	public static ResKey ERROR_LIMIT_WITHOUT_CEILING;

	/**
	 * Shown at the tokens of a role budget in the configuration.
	 *
	 * @en Give tokens, money, or both. The value 0 exempts the role from the budget.
	 * @de Geben Sie Token, Geld oder beides an. Der Wert 0 nimmt die Rolle vom Budget aus.
	 */
	public static ResKey ERROR_ROLE_BUDGET_WITHOUT_FIGURE;

	/**
	 * Shown in the configuration of a limit that names a role.
	 *
	 * @en A limit for a role counts separately for each account. Choose the account here, or remove the
	 *     role.
	 * @de Ein Limit für eine Rolle zählt für jedes Konto getrennt. Wählen Sie hier das Konto aus, oder
	 *     entfernen Sie die Rolle.
	 */
	public static ResKey ERROR_ROLE_NOT_PER_ACCOUNT;

	/**
	 * Shown at the hours of a rolling window in the configuration of a limit.
	 *
	 * @en A rolling window needs a positive number of hours.
	 * @de Ein gleitender Zeitraum braucht eine positive Anzahl Stunden.
	 */
	public static ResKey ERROR_HOURS_NOT_POSITIVE;

	/**
	 * Remark on the hours of a limit that counts a calendar day or month.
	 *
	 * @en The hours have no effect: only a rolling window has a length to choose.
	 * @de Die Stunden haben keine Wirkung: Nur ein gleitender Zeitraum hat eine wählbare Länge.
	 */
	public static ResKey WARN_HOURS_WITHOUT_EFFECT;

	static {
		initConstants(I18NConstants.class);
	}
}
