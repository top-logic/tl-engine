/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants of the {@code ai...} TL-Script functions.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * A session function was given something that is not an agent session.
	 *
	 * @en This is not an agent session.
	 * @de Das ist keine Agentensitzung.
	 */
	public static ResKey ERROR_NOT_A_SESSION;

	/**
	 * The acting account has no right to write the session (operation Write on the session in the
	 * model-based security).
	 *
	 * @en You may not change this agent session.
	 * @de Sie dürfen diese Agentensitzung nicht ändern.
	 */
	public static ResKey ERROR_SESSION_WRITE_DENIED;

	/**
	 * A rename was asked for without a new title.
	 *
	 * @en A chat needs a title.
	 * @de Ein Chat braucht einen Titel.
	 */
	public static ResKey ERROR_SESSION_TITLE_EMPTY;

	/**
	 * An AI run ended without an answer, and the provider said why.
	 *
	 * @en The AI request failed ({0}): {1}
	 * @de Die KI-Anfrage ist fehlgeschlagen ({0}): {1}
	 */
	public static ResKey2 ERROR_RUN_FAILED__KIND_MESSAGE;

	/**
	 * An AI run ended without an answer, with nothing said about why.
	 *
	 * @en The AI request produced no answer ({0}).
	 * @de Die KI-Anfrage hat keine Antwort geliefert ({0}).
	 */
	public static ResKey1 ERROR_RUN_WITHOUT_ANSWER__REASON;

	/**
	 * The response format of an {@code aiChat} call is neither "text", "json" nor a schema map.
	 *
	 * @en Unknown response format: {0}. Expected "text", "json" or a map with a "schema".
	 * @de Unbekanntes Antwortformat: {0}. Erwartet werden "text", "json" oder eine Map mit
	 *     "schema".
	 */
	public static ResKey1 ERROR_UNKNOWN_RESPONSE_FORMAT__VALUE;

	/**
	 * The tools of an {@code aiChat} call contain names that no available tool has.
	 *
	 * @en Unknown tools: {0}. The function aiTools() lists the names of the available tools.
	 * @de Unbekannte Tools: {0}. Die Funktion aiTools() listet die Namen der verfügbaren Tools
	 *     auf.
	 */
	public static ResKey1 ERROR_UNKNOWN_TOOLS__NAMES;

	/**
	 * The output limit of an {@code aiChat} call is zero or negative.
	 *
	 * @en The argument {0} must be a positive number of tokens, but is {1}.
	 * @de Das Argument {0} muss eine positive Anzahl von Token sein, ist aber {1}.
	 */
	public static ResKey2 ERROR_MAX_TOKENS_NOT_POSITIVE__ARGUMENT_VALUE;

	/**
	 * A run of a script function ended at the output limit of its last request, so that its answer
	 * is cut off or missing.
	 *
	 * @en The answer was cut off at the output limit of {0} tokens. The limit comes from the argument
	 *     maxTokens or the setting "Max. Tokens" of the agent, otherwise from the model catalog
	 *     (max-output in model-overrides).
	 * @de Die Antwort wurde an der Ausgabegrenze von {0} Token abgeschnitten. Die Grenze kommt aus
	 *     dem Argument maxTokens oder der Einstellung „Max. Tokens“ des Agenten, sonst aus dem
	 *     Modellkatalog (max-output in model-overrides).
	 */
	public static ResKey1 ERROR_OUTPUT_LIMIT_REACHED__TOKENS;

	/**
	 * A run of a script function ended at the output limit of its last request, and the provider
	 * reported how much of the last answer was thinking.
	 *
	 * @en The answer was cut off at the output limit of {0} tokens, {1} of them were used for
	 *     thinking. A lower reasoning effort leaves more for the answer (the argument
	 *     reasoningEffort of aiChat or the setting "Reasoning effort" of the agent). The limit comes
	 *     from the argument maxTokens or the setting "Max. Tokens" of the agent, otherwise from the
	 *     model catalog (max-output in model-overrides).
	 * @de Die Antwort wurde an der Ausgabegrenze von {0} Token abgeschnitten, davon wurden {1} für das
	 *     Nachdenken verbraucht. Ein geringerer Reasoning-Aufwand lässt mehr für die Antwort übrig
	 *     (das Argument reasoningEffort von aiChat oder die Einstellung „Reasoning-Aufwand“ des
	 *     Agenten). Die Grenze kommt aus dem Argument maxTokens oder der Einstellung „Max. Tokens“
	 *     des Agenten, sonst aus dem Modellkatalog (max-output in model-overrides).
	 */
	public static ResKey2 ERROR_OUTPUT_LIMIT_REACHED__TOKENS_THINKING;

	/**
	 * A run of a script function whose request stated no output limit ended at the output limit of
	 * the model, so that its answer is cut off or missing.
	 *
	 * @en The answer was cut off at the output limit of the model, which the model catalog does not
	 *     know. Set a limit with the argument maxTokens or the setting "Max. Tokens" of the agent,
	 *     or give the model max-output in model-overrides.
	 * @de Die Antwort wurde an der Ausgabegrenze des Modells abgeschnitten, die der Modellkatalog
	 *     nicht kennt. Setzen Sie eine Grenze mit dem Argument maxTokens oder der Einstellung
	 *     „Max. Tokens“ des Agenten, oder geben Sie dem Modell max-output in model-overrides.
	 */
	public static ResKey ERROR_MODEL_OUTPUT_LIMIT_REACHED;

	/**
	 * A run of a script function whose request stated no output limit ended at the output limit of
	 * the model, and the provider reported how much of the last answer was thinking.
	 *
	 * @en The answer was cut off at the output limit of the model, which the model catalog does not
	 *     know. {0} tokens were used for thinking. A lower reasoning effort leaves more for the answer
	 *     (the argument reasoningEffort of aiChat or the setting "Reasoning effort" of the agent). Set
	 *     a limit with the argument maxTokens or the setting "Max. Tokens" of the agent, or give the
	 *     model max-output in model-overrides.
	 * @de Die Antwort wurde an der Ausgabegrenze des Modells abgeschnitten, die der Modellkatalog
	 *     nicht kennt. {0} Token wurden für das Nachdenken verbraucht. Ein geringerer
	 *     Reasoning-Aufwand lässt mehr für die Antwort übrig (das Argument reasoningEffort von aiChat
	 *     oder die Einstellung „Reasoning-Aufwand“ des Agenten). Setzen Sie eine Grenze mit dem
	 *     Argument maxTokens oder der Einstellung „Max. Tokens“ des Agenten, oder geben Sie dem
	 *     Modell max-output in model-overrides.
	 */
	public static ResKey1 ERROR_MODEL_OUTPUT_LIMIT_REACHED__THINKING;

	/**
	 * A run of a script function ended because its input and the answer filled the context window
	 * of the model, before the output limit was reached; a higher output limit does not help.
	 *
	 * @en The answer was cut off because the input and the answer fill the context window of the
	 *     model. Shorten the input or choose a model with a larger context window.
	 * @de Die Antwort wurde abgeschnitten, weil Eingabe und Antwort das Kontextfenster des Modells
	 *     füllen. Kürzen Sie die Eingabe oder wählen Sie ein Modell mit größerem Kontextfenster.
	 */
	public static ResKey ERROR_CONTEXT_WINDOW_FULL;

	/**
	 * The response format of an {@code aiChat} call is a map, but carries no JSON schema.
	 *
	 * @en A response format map needs a "schema" entry holding the JSON schema of the answer.
	 * @de Eine Antwortformat-Map braucht einen Eintrag "schema" mit dem JSON-Schema der Antwort.
	 */
	public static ResKey ERROR_RESPONSE_FORMAT_WITHOUT_SCHEMA;

	/**
	 * An {@code aiChat} call names a model other than the default model, and the model access policy
	 * lets the acting account choose no model.
	 *
	 * <p>
	 * Takes the place of the refusal of the policy for this case, which names the model of an agent:
	 * a call of {@code aiChat} has no agent.
	 * </p>
	 *
	 * @en The model {0} is not available to you. A call without an agent runs on the default model of
	 *     the application.
	 * @de Das Modell {0} steht Ihnen nicht zur Verfügung. Ein Aufruf ohne Agent läuft mit dem
	 *     Standardmodell der Anwendung.
	 */
	public static ResKey1 ERROR_MODEL_NOT_THE_DEFAULT__MODEL;

	/**
	 * A memory function was given something that is not a memory.
	 *
	 * @en This is not a memory.
	 * @de Das ist keine Erinnerung.
	 */
	public static ResKey ERROR_NOT_A_MEMORY;

	/**
	 * The acting account has no right to write the memory (operation Write on the memory in the
	 * model-based security).
	 *
	 * @en You may not change this memory.
	 * @de Sie dürfen diese Erinnerung nicht ändern.
	 */
	public static ResKey ERROR_MEMORY_WRITE_DENIED;

	/**
	 * A document function was given something that is not a document an agent wrote.
	 *
	 * @en This is not a document of a conversation.
	 * @de Das ist kein Dokument eines Gesprächs.
	 */
	public static ResKey ERROR_NOT_A_DOCUMENT;

	/**
	 * The acting account has no right to write the document (operation Write on the document in
	 * the model-based security).
	 *
	 * @en You may not change this document.
	 * @de Sie dürfen dieses Dokument nicht ändern.
	 */
	public static ResKey ERROR_DOCUMENT_WRITE_DENIED;

	/**
	 * A non-administrator asked to clear a model health mark.
	 *
	 * @en Only an administrator can reset the health of a model.
	 * @de Nur eine Administratorin oder ein Administrator kann den Zustand eines Modells zurücksetzen.
	 */
	public static ResKey ERROR_MODEL_HEALTH_NOT_ADMIN;

	/**
	 * A model health function was called while the LLM providers are not running.
	 *
	 * @en The LLM providers are not running, so no model health is known.
	 * @de Die LLM-Anbieter laufen nicht, daher ist kein Modellzustand bekannt.
	 */
	public static ResKey ERROR_MODEL_HEALTH_UNAVAILABLE;

	/**
	 * A non-administrator asked to update or reset the model catalog.
	 *
	 * @en Only an administrator can update or reset the model catalog.
	 * @de Nur eine Administratorin oder ein Administrator kann den Modellkatalog aktualisieren oder
	 *     zurücksetzen.
	 */
	public static ResKey ERROR_MODEL_CATALOG_NOT_ADMIN;

	/**
	 * The model catalog was to be updated or reset while the LLM providers are not running.
	 *
	 * @en The LLM providers are not running, so their model catalog cannot be changed.
	 * @de Die LLM-Anbieter laufen nicht, daher kann ihr Modellkatalog nicht geändert werden.
	 */
	public static ResKey ERROR_MODEL_CATALOG_UNAVAILABLE;

	/**
	 * Error when {@code aiResearch} is called without a question.
	 *
	 * @en A research needs a question.
	 * @de Eine Recherche braucht eine Frage.
	 */
	public static ResKey ERROR_RESEARCH_QUESTION_EMPTY;

	/**
	 * Error when {@code aiResearch} is given an effort level the research skill does not know.
	 *
	 * @en Unknown research effort: {0}. Use "quick", "standard" or "deep".
	 * @de Unbekannter Rechercheumfang: {0}. Erlaubt sind "quick", "standard" und "deep".
	 */
	public static ResKey1 ERROR_RESEARCH_EFFORT__VALUE;

	/**
	 * Error when {@code aiResearch} names an account that does not exist.
	 *
	 * @en There is no account {0}.
	 * @de Es gibt kein Konto {0}.
	 */
	public static ResKey1 ERROR_RESEARCH_UNKNOWN_OWNER__NAME;

	/**
	 * Error when {@code aiResearch} is called without an account and names none.
	 *
	 * @en A research needs an owner. Without a logged-in account, name the owner.
	 * @de Eine Recherche braucht einen Eigentümer. Ohne angemeldetes Konto geben Sie den Eigentümer an.
	 */
	public static ResKey ERROR_RESEARCH_NO_OWNER;

	/**
	 * Error when a logged-in account starts a research for another account.
	 *
	 * @en You can start a research only for yourself.
	 * @de Sie können eine Recherche nur für sich selbst starten.
	 */
	public static ResKey ERROR_RESEARCH_OTHER_OWNER;

	/**
	 * Title of the chat that records a research started without a chat window.
	 *
	 * @en Research: {0}
	 * @de Recherche: {0}
	 */
	public static ResKey1 RESEARCH_SESSION_TITLE__QUESTION;

	/**
	 * Warning of the agent activity monitor while no exchange rate converts the cost of today's runs
	 * into the system currency {0}, and no money budget is configured.
	 *
	 * @en No exchange rate USD -> {0}: costs are shown in USD. Enter the conversion factor of USD under
	 *     Administration > System > Currencies.
	 * @de Kein Wechselkurs USD -> {0}: Kosten werden in USD angezeigt. Den Umrechnungsfaktor von USD
	 *     geben Sie unter Administration > System > Währungen ein.
	 */
	public static ResKey1 COST_NO_RATE__CURRENCY;

	/**
	 * Warning of the agent activity monitor while no exchange rate converts the cost of today's runs
	 * into the system currency {0}, so the configured money budget is not checked.
	 *
	 * @en No exchange rate USD -> {0}: the money budget is not checked, costs are shown in USD. Enter the
	 *     conversion factor of USD under Administration > System > Currencies.
	 * @de Kein Wechselkurs USD -> {0}: Geldbudget wird nicht geprüft, Kosten werden in USD angezeigt.
	 *     Den Umrechnungsfaktor von USD geben Sie unter Administration > System > Währungen ein.
	 */
	public static ResKey1 COST_NO_RATE_BUDGET_UNCHECKED__CURRENCY;

	static {
		initConstants(I18NConstants.class);
	}
}
