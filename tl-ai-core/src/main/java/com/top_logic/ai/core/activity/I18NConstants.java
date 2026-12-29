/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;

/**
 * Messages of the agent activity monitor that all its user interfaces share.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Name of the period spanning all recorded runs and usage.
	 *
	 * @en All
	 * @de Alle
	 */
	public static ResKey PERIOD_ALL;

	/**
	 * Name of the period of yesterday and today.
	 *
	 * @en 1 day
	 * @de 1 Tag
	 */
	public static ResKey PERIOD_ONE_DAY;

	/**
	 * Name of the period of the last {0} days.
	 *
	 * @en {0} days
	 * @de {0} Tage
	 */
	public static ResKey1 PERIOD_DAYS__COUNT;

	/**
	 * Name of a period whose days were entered by hand.
	 *
	 * @en Custom
	 * @de Benutzerdefiniert
	 */
	public static ResKey PERIOD_CUSTOM;

	/**
	 * A number of tokens given in millions.
	 *
	 * @en {0} M
	 * @de {0} Mio.
	 */
	public static ResKey1 MILLION_TOKENS__COUNT;

	/**
	 * What a chart says instead of showing bars while no run started in its period.
	 *
	 * @en No runs in the selected period.
	 * @de Keine Läufe im gewählten Zeitraum.
	 */
	public static ResKey CHART_NO_RUNS;

	/**
	 * What a chart of tokens says instead of showing bars while nothing was consumed in its period.
	 *
	 * @en No consumption in the selected period.
	 * @de Kein Verbrauch im gewählten Zeitraum.
	 */
	public static ResKey CHART_NO_USAGE;

	/**
	 * What a chart of costs says instead of showing bars while no cost was recorded in its period.
	 *
	 * @en No recorded cost in the selected period.
	 * @de Keine erfassten Kosten im gewählten Zeitraum.
	 */
	public static ResKey CHART_NO_COSTS;

	/**
	 * Who is named for usage that belongs to no account.
	 *
	 * @en No account
	 * @de Ohne Konto
	 */
	public static ResKey CHART_NO_ACCOUNT;

	/**
	 * Who is named for the usage of all accounts the reader may not see.
	 *
	 * @en Other accounts
	 * @de Andere Konten
	 */
	public static ResKey CHART_OTHER_ACCOUNTS;

	/**
	 * What a chart says instead of showing bars when its period has not started yet.
	 *
	 * @en The selected period lies in the future.
	 * @de Der gewählte Zeitraum liegt in der Zukunft.
	 */
	public static ResKey CHART_PERIOD_IN_FUTURE;

	/**
	 * Name of the series of a chart counting runs.
	 *
	 * @en Runs
	 * @de Läufe
	 */
	public static ResKey CHART_RUNS;

	/**
	 * Name of the series of a chart summing input and output tokens.
	 *
	 * @en Billable tokens
	 * @de Abrechenbare Token
	 */
	public static ResKey CHART_BILLABLE_TOKENS;

	/**
	 * Name of the series of the output tokens without the thinking tokens, which are a series of their own.
	 *
	 * @en Output tokens without thinking
	 * @de Ausgabe-Token ohne Denken
	 */
	public static ResKey CHART_OUTPUT_WITHOUT_THINKING;

	/**
	 * Label of the command requesting cancellation of a running agent run.
	 *
	 * @en Request cancellation
	 * @de Abbruch anfordern
	 * @tooltip Asks the node executing this run to stop it. The run ends as CANCELLED at its next
	 *          agent-loop turn, so this does not take effect instantly. A run that waits for a free
	 *          worker ends when it is its turn, without having started.
	 */
	public static ResKey REQUEST_CANCEL;

	/**
	 * Question asked before a cancellation is requested.
	 *
	 * @en Request cancellation of this run? It ends as CANCELLED at its next turn; data it has already written remains.
	 * @de Für diesen Lauf einen Abbruch anfordern? Der Lauf endet mit seinem nächsten Turn als ABGEBROCHEN; bereits geschriebene Daten bleiben bestehen.
	 */
	public static ResKey REQUEST_CANCEL_CONFIRM;

	/**
	 * Message shown after the cancel marker was written.
	 *
	 * @en Cancellation requested. The run ends at its next turn.
	 * @de Abbruch angefordert. Der Lauf endet mit seinem nächsten Turn.
	 */
	public static ResKey REQUEST_CANCEL_SENT;

	/**
	 * Message shown when there was nothing left to cancel.
	 *
	 * @en The run is no longer running, or a cancellation was already requested.
	 * @de Der Lauf läuft nicht mehr, oder ein Abbruch wurde bereits angefordert.
	 */
	public static ResKey REQUEST_CANCEL_NOT_RUNNING;

	/**
	 * Reason the cancel command is disabled because nothing is selected.
	 *
	 * @en Select a run first.
	 * @de Zuerst einen Lauf auswählen.
	 */
	public static ResKey REQUEST_CANCEL_DISABLED_NO_RUN;

	/**
	 * Reason the cancel command is disabled because the execution store is not running here.
	 *
	 * @en The agent execution store is not active, so a run cannot be cancelled.
	 * @de Der Dienst für Agentenausführungen ist nicht aktiv, ein Lauf kann nicht abgebrochen werden.
	 */
	public static ResKey REQUEST_CANCEL_DISABLED_NO_STORE;

	/**
	 * Reason the cancel command is disabled for a run that has already ended.
	 *
	 * @en The run has already ended.
	 * @de Der Lauf ist bereits beendet.
	 */
	public static ResKey REQUEST_CANCEL_DISABLED_TERMINAL;

	/**
	 * Reason the cancel command is disabled for a run whose cancellation is already pending.
	 *
	 * @en A cancellation has already been requested for this run.
	 * @de Für diesen Lauf wurde bereits ein Abbruch angefordert.
	 */
	public static ResKey REQUEST_CANCEL_DISABLED_PENDING;

	/**
	 * Reason the cancel command is disabled for a user who may not change the run.
	 *
	 * @en You do not have the right to cancel this run.
	 * @de Sie haben nicht das Recht, diesen Lauf abzubrechen.
	 */
	public static ResKey REQUEST_CANCEL_DISABLED_DENIED;

	static {
		initConstants(I18NConstants.class);
	}
}
