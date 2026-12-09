/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.basic.util.ResKey4;

/**
 * I18N constants for the provider package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Label of the command that loads the available models from the provider endpoint.
	 *
	 * @en Load models
	 * @de Modelle laden
	 */
	public static ResKey LOAD_MODELS;

	/**
	 * Tooltip of the button that clears the model allowlist.
	 *
	 * @en Clear models
	 * @de Modelle leeren
	 */
	public static ResKey CLEAR_MODELS;

	/**
	 * Info message reporting how many model IDs were appended to the models field.
	 *
	 * @en {0} model(s) added.
	 * @de {0} Modell(e) hinzugefügt.
	 */
	public static ResKey1 LOADED_MODELS__COUNT;

	/**
	 * Info message shown when no models were received from the server of the provider.
	 *
	 * @en The server of the provider delivered no list of models: it is not reachable, it refuses
	 *     the request, or it offers no such list. Enter the model IDs by hand.
	 * @de Der Server des Anbieters hat keine Modellliste geliefert: Er ist nicht erreichbar, er
	 *     lehnt die Anfrage ab oder er bietet keine solche Liste an. Tragen Sie die Modell-IDs von
	 *     Hand ein.
	 */
	public static ResKey NO_MODELS_FROM_ENDPOINT;

	/**
	 * Column of the table of configured models: the provider of the model.
	 *
	 * @en Provider
	 * @de Anbieter
	 */
	public static ResKey MODEL_DATA_PROVIDER;

	/**
	 * Column of the table of configured models: the ID of the model.
	 *
	 * @en Model
	 * @de Modell
	 */
	public static ResKey MODEL_DATA_MODEL;

	/**
	 * Column of the table of configured models: where the data of the model comes from.
	 *
	 * @en Data source
	 * @de Datenquelle
	 */
	public static ResKey MODEL_DATA_SOURCE;

	/**
	 * Column of the table of configured models: the context window of the model in tokens.
	 *
	 * @en Context window
	 * @de Kontextfenster
	 */
	public static ResKey MODEL_DATA_CONTEXT_WINDOW;

	/**
	 * Column of the table of configured models: the maximum output of the model in tokens.
	 *
	 * @en Max. output
	 * @de Max. Ausgabe
	 */
	public static ResKey MODEL_DATA_MAX_OUTPUT;

	/**
	 * Column of the table of configured models: the input price and the output price of the
	 * model.
	 *
	 * @en Price input / output
	 * @de Preis Eingabe / Ausgabe
	 */
	public static ResKey MODEL_DATA_PRICE;

	/**
	 * Column of the table of configured models: what the model supports.
	 *
	 * @en Supports
	 * @de Unterstützt
	 */
	public static ResKey MODEL_DATA_CAPABILITIES;

	/**
	 * Capability of a model in the table of configured models.
	 *
	 * @en Reasoning
	 * @de Reasoning
	 */
	public static ResKey MODEL_DATA_REASONING;

	/**
	 * Capability of a model in the table of configured models.
	 *
	 * @en Tool calls
	 * @de Tool-Aufrufe
	 */
	public static ResKey MODEL_DATA_TOOL_CALLS;

	/**
	 * Data source of a model in the table of configured models that neither the catalog nor the
	 * own model data describe.
	 *
	 * @en No data
	 * @de Keine Daten
	 */
	public static ResKey MODEL_DATA_NONE;

	/**
	 * Price of a model in the table of configured models whose data names no price.
	 *
	 * @en No price
	 * @de Kein Preis
	 */
	public static ResKey MODEL_DATA_NO_PRICE;

	/**
	 * Text below the table of configured models.
	 *
	 * @en The table shows the data the running service uses for the configured models. Limits are
	 *     in tokens, prices in US dollars per million tokens. A change of this form applies when
	 *     it is saved and the service is restarted.
	 * @de Die Tabelle zeigt die Daten, mit denen der laufende Dienst die konfigurierten Modelle
	 *     verwendet. Grenzen in Token, Preise in US-Dollar je Million Token. Eine Änderung in
	 *     diesem Formular wirkt, wenn sie gespeichert und der Dienst neu gestartet ist.
	 */
	public static ResKey MODEL_DATA_LEGEND;

	/**
	 * Text below the table of configured models, if it lists a model without data.
	 *
	 * @en For a model without data, the service uses default values: a context window of {0}
	 *     tokens, a maximum output of {1} tokens, with tool calls and temperature, without
	 *     reasoning. Enter the values of the model under "Own model data".
	 * @de Für ein Modell ohne Daten verwendet der Dienst Standardwerte: Kontextfenster {0} Token,
	 *     maximale Ausgabe {1} Token, mit Tool-Aufrufen und Temperatur, ohne Reasoning. Tragen Sie
	 *     die Werte des Modells unter „Eigene Modelldaten“ ein.
	 */
	public static ResKey2 MODEL_DATA_MISSING__CONTEXT_OUTPUT;

	/**
	 * Text below the table of configured models, if it lists a model without price.
	 *
	 * @en A run on a model without price costs nothing in a money budget. The token budgets still
	 *     count it.
	 * @de Ein Lauf auf einem Modell ohne Preis kostet in einem Geldbudget nichts. Die Token-Budgets
	 *     zählen ihn weiterhin.
	 */
	public static ResKey MODEL_DATA_PRICE_MISSING;

	/**
	 * Text in place of the table of configured models, if no provider is configured with a model.
	 *
	 * @en The running service has no model: no provider is configured with models.
	 * @de Der laufende Dienst hat kein Modell: Bei keinem Anbieter sind Modelle eingetragen.
	 */
	public static ResKey MODEL_DATA_NO_MODELS;

	/**
	 * Label of the button that reads the data of the models and the state of the catalog again.
	 *
	 * @en Refresh
	 * @de Aktualisieren
	 */
	public static ResKey MODEL_DATA_REFRESH;

	/**
	 * State of the model catalog while the LLM provider service is not running.
	 *
	 * @en The LLM provider service is not running. The data of the models is known only while it
	 *     runs.
	 * @de Der LLM-Anbieterdienst läuft nicht. Die Daten der Modelle sind nur bekannt, solange er
	 *     läuft.
	 */
	public static ResKey CATALOG_SERVICE_NOT_RUNNING;

	/**
	 * State of the model catalog when loading the current catalog is switched off.
	 *
	 * @en The current catalog is not loaded: the catalog data comes from the bundled catalog, which
	 *     is delivered with the application. To load the current catalog, switch on "Load current
	 *     catalog" under "Advanced".
	 * @de Der aktuelle Katalog wird nicht geladen: Die Katalogdaten stammen aus dem mitgelieferten
	 *     Katalog der Anwendung. Um den aktuellen Katalog zu laden, schalten Sie unter „Erweitert“
	 *     die Einstellung „Aktuellen Katalog laden“ ein.
	 */
	public static ResKey CATALOG_SWITCHED_OFF;

	/**
	 * State of the model catalog when loading the current catalog is switched on, but no provider
	 * looks its models up in the catalog.
	 *
	 * @en The current catalog is not loaded: no provider looks its models up in the catalog.
	 * @de Der aktuelle Katalog wird nicht geladen: Kein Anbieter schlägt seine Modelle im Katalog
	 *     nach.
	 */
	public static ResKey CATALOG_NOT_REQUESTED;

	/**
	 * State of the model catalog while the current catalog is being loaded.
	 *
	 * @en The current catalog is being loaded from {0}. Until it has arrived, the catalog data
	 *     comes from the bundled catalog.
	 * @de Der aktuelle Katalog wird gerade von {0} geladen. Bis er eingetroffen ist, stammen die
	 *     Katalogdaten aus dem mitgelieferten Katalog.
	 */
	public static ResKey1 CATALOG_LOADING__URL;

	/**
	 * State of the model catalog after the current catalog was loaded.
	 *
	 * @en The current catalog was loaded from {0} on {1}.
	 * @de Der aktuelle Katalog wurde am {1} von {0} geladen.
	 */
	public static ResKey2 CATALOG_LOADED__URL_TIME;

	/**
	 * State of the model catalog after loading the current catalog failed.
	 *
	 * @en The current catalog could not be loaded from {0}: {1}. The catalog data comes from the
	 *     bundled catalog. The service loads the current catalog again when it is restarted.
	 * @de Der aktuelle Katalog konnte nicht von {0} geladen werden: {1}. Die Katalogdaten stammen aus
	 *     dem mitgelieferten Katalog. Der Dienst lädt den aktuellen Katalog erneut, wenn er neu
	 *     gestartet wird.
	 */
	public static ResKey2 CATALOG_FAILED__URL_REASON;

	/**
	 * Error message shown when model discovery against the provider endpoint fails.
	 *
	 * @en Model discovery failed. Enter the model names manually.
	 * @de Die Modellabfrage ist fehlgeschlagen. Bitte die Modellnamen manuell eingeben.
	 */
	public static ResKey MODEL_DISCOVERY_FAILED;

	/**
	 * Error of a run that needs an AI model while no provider is configured at all.
	 *
	 * @en No AI provider is configured.
	 * @de Es ist kein KI-Anbieter eingerichtet.
	 */
	public static ResKey ERROR_NO_PROVIDER_CONFIGURED;

	/**
	 * Error of a run that needs an AI model while no configured provider has its credentials.
	 *
	 * @en No AI provider is available. Provide the API key of a provider as one of the secrets {0}.
	 * @de Es ist kein KI-Anbieter verfügbar. Hinterlegen Sie den API-Schlüssel eines Anbieters als
	 *     eines der Secrets {0}.
	 */
	public static ResKey1 ERROR_NO_PROVIDER_AVAILABLE__SECRETS;

	/**
	 * A list of secrets in a message, the given list extended by the given secret.
	 *
	 * @en {0}, {1}
	 * @de {0}, {1}
	 */
	public static ResKey2 SECRET_LIST__LIST_SECRET;

	/**
	 * Error of a run on a model whose provider does not have its credentials.
	 *
	 * @en The AI model {0} cannot be used: the credentials of its provider {1} are not available.
	 *     Provide the secret {2}.
	 * @de Das KI-Modell {0} kann nicht verwendet werden: Die Zugangsdaten seines Anbieters {1} sind
	 *     nicht verfügbar. Hinterlegen Sie das Secret {2}.
	 */
	public static ResKey3 ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER_SECRET;

	/**
	 * Error of a run on a model whose provider does not have its credentials, when the provider
	 * cannot tell where they come from.
	 *
	 * @en The AI model {0} cannot be used: the credentials of its provider {1} are not available.
	 * @de Das KI-Modell {0} kann nicht verwendet werden: Die Zugangsdaten seines Anbieters {1} sind
	 *     nicht verfügbar.
	 */
	public static ResKey2 ERROR_PROVIDER_UNAVAILABLE__MODEL_PROVIDER;

	/**
	 * Error of the model discovery of a provider that does not have its credentials.
	 *
	 * @en The models cannot be loaded: the credentials of the provider {0} are not available.
	 *     Provide the secret {1}.
	 * @de Die Modelle können nicht geladen werden: Die Zugangsdaten des Anbieters {0} sind nicht
	 *     verfügbar. Hinterlegen Sie das Secret {1}.
	 */
	public static ResKey2 ERROR_DISCOVERY_UNAVAILABLE__PROVIDER_SECRET;

	/**
	 * Error of the model discovery of a provider that does not have its credentials, when the
	 * provider cannot tell where they come from.
	 *
	 * @en The models cannot be loaded: the credentials of the provider {0} are not available.
	 * @de Die Modelle können nicht geladen werden: Die Zugangsdaten des Anbieters {0} sind nicht
	 *     verfügbar.
	 */
	public static ResKey1 ERROR_DISCOVERY_UNAVAILABLE__PROVIDER;

	/**
	 * Start error of a Google Vertex AI provider with a model whose publisher is neither configured
	 * nor derivable from its name.
	 *
	 * @en The Google Vertex AI provider {0} cannot serve the model {1}: its publisher is unknown.
	 *     Configure the publisher of the model in the model settings of the provider.
	 * @de Der Google-Vertex-AI-Anbieter {0} kann das Modell {1} nicht bereitstellen: Sein Herausgeber
	 *     ist unbekannt. Konfigurieren Sie den Herausgeber des Modells in den Modelleinstellungen des
	 *     Anbieters.
	 */
	public static ResKey2 ERROR_VERTEX_NO_PUBLISHER__PROVIDER_MODEL;

	/**
	 * Start error of a Google Vertex AI provider with a model of a publisher it cannot address.
	 *
	 * @en The Google Vertex AI provider {0} cannot serve the model {1}: the publisher {2} is not
	 *     supported. Supported publishers: {3}.
	 * @de Der Google-Vertex-AI-Anbieter {0} kann das Modell {1} nicht bereitstellen: Der Herausgeber
	 *     {2} wird nicht unterstützt. Unterstützte Herausgeber: {3}.
	 */
	public static ResKey4 ERROR_VERTEX_UNSUPPORTED_PUBLISHER__PROVIDER_MODEL_PUBLISHER_SUPPORTED;

	/**
	 * Error of a model reference whose model several providers offer, so that the reference must
	 * name the provider.
	 *
	 * @en The model {0} is offered by several providers. Reference it together with one of them: {1}.
	 * @de Das Modell {0} wird von mehreren Anbietern angeboten. Geben Sie es zusammen mit einem davon
	 *     an: {1}.
	 */
	public static ResKey2 ERROR_MODEL_REF_AMBIGUOUS__MODEL_REFS;

	/**
	 * Error of a model reference whose model no configured provider offers.
	 *
	 * @en No configured provider offers the model {0}. Configured models: {1}.
	 * @de Kein konfigurierter Anbieter bietet das Modell {0} an. Konfigurierte Modelle: {1}.
	 */
	public static ResKey2 ERROR_MODEL_REF_UNKNOWN__MODEL_REFS;

	/**
	 * Error of a model reference while no configured provider offers any model.
	 *
	 * @en The model {0} cannot be used: No configured provider offers a model.
	 * @de Das Modell {0} kann nicht verwendet werden: Kein konfigurierter Anbieter bietet ein Modell
	 *     an.
	 */
	public static ResKey1 ERROR_MODEL_REF_NO_MODELS__MODEL;

	/**
	 * Error of a model reference naming a provider that does not offer the model.
	 *
	 * @en The provider {0} does not offer the model {1}. Possible references: {2}.
	 * @de Der Anbieter {0} bietet das Modell {1} nicht an. Mögliche Angaben: {2}.
	 */
	public static ResKey3 ERROR_MODEL_REF_NOT_OFFERED__PROVIDER_MODEL_REFS;

	static {
		initConstants(I18NConstants.class);
	}
}
