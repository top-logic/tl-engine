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
	 * Label of the option that adds a provider of the given provider class, configured from
	 * scratch, as opposed to a provider of the model catalog.
	 *
	 * @en Custom provider: {0}
	 * @de Eigener Anbieter: {0}
	 */
	public static ResKey1 CUSTOM_PROVIDER__TYPE;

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

	/**
	 * Error of an update of the model catalog whose download failed.
	 *
	 * @en The model catalog could not be downloaded from {0}: {1}. The catalog in use stays
	 *     unchanged.
	 * @de Der Modellkatalog konnte nicht von {0} heruntergeladen werden: {1}. Der verwendete Katalog
	 *     bleibt unverändert.
	 */
	public static ResKey2 ERROR_MODEL_CATALOG_DOWNLOAD_FAILED__URL_REASON;

	/**
	 * Error of an update of the model catalog whose download is no readable catalog.
	 *
	 * @en The answer of {0} is no readable model catalog: {1}. The catalog in use stays unchanged.
	 * @de Die Antwort von {0} ist kein lesbarer Modellkatalog: {1}. Der verwendete Katalog bleibt
	 *     unverändert.
	 */
	public static ResKey2 ERROR_MODEL_CATALOG_UNREADABLE__URL_REASON;

	/**
	 * Error of an update or a reset of the model catalog that the database refused.
	 *
	 * @en The model catalog could not be stored in the database: {0}. The catalog in use stays
	 *     unchanged.
	 * @de Der Modellkatalog konnte nicht in der Datenbank gespeichert werden: {0}. Der verwendete
	 *     Katalog bleibt unverändert.
	 */
	public static ResKey1 ERROR_MODEL_CATALOG_NOT_STORED__REASON;

	/**
	 * Error of an update or a reset of the model catalog without a database.
	 *
	 * @en The model catalog cannot be stored: The application has no database connection.
	 * @de Der Modellkatalog kann nicht gespeichert werden: Die Anwendung hat keine
	 *     Datenbankverbindung.
	 */
	public static ResKey ERROR_MODEL_CATALOG_NO_DATABASE;

	/**
	 * Error of a reasoning effort that is not on the scale.
	 *
	 * @en The reasoning effort "{0}" does not exist. Allowed values: {1}.
	 * @de Den Reasoning-Aufwand "{0}" gibt es nicht. Erlaubte Werte: {1}.
	 */
	public static ResKey2 ERROR_INVALID_REASONING_EFFORT__VALUE_ALLOWED;

	/**
	 * Error of a configuration value that must be a JSON object.
	 *
	 * @en A JSON object is expected, not: {0}
	 * @de Erwartet wird ein JSON-Objekt, nicht: {0}
	 */
	public static ResKey1 ERROR_NO_JSON_OBJECT__VALUE;

	/**
	 * Error of parameters switching the reasoning off that contain fields the application writes.
	 *
	 * @en The application writes these fields of the request itself: {0}
	 * @de Diese Felder der Anfrage schreibt die Anwendung selbst: {0}
	 */
	public static ResKey1 ERROR_REASONING_OFF_RESERVED_FIELDS__NAMES;

	/**
	 * Error of a model call refused because the usage limit of the provider account is exhausted.
	 *
	 * @en The usage limit of the account for the AI model is exhausted. Sending again does not help until
	 *     the limit is renewed. Administrators can raise it at the provider of the model.
	 * @de Das Nutzungslimit des Kontos für das KI-Modell ist ausgeschöpft. Erneutes Senden hilft erst,
	 *     wenn das Limit erneuert ist. Die Administration kann es beim Anbieter des Modells erhöhen.
	 */
	public static ResKey ERROR_USAGE_LIMIT_EXHAUSTED;

	/**
	 * Error of a model call refused because the usage limit of the provider account is exhausted, with
	 * the time the limit is renewed.
	 *
	 * @en The usage limit of the account for the AI model is exhausted until {0,medium-date-time}. Sending
	 *     again does not help before that. Administrators can raise the limit at the provider of the model.
	 * @de Das Nutzungslimit des Kontos für das KI-Modell ist bis {0,medium-date-time} ausgeschöpft.
	 *     Erneutes Senden hilft vorher nicht. Die Administration kann das Limit beim Anbieter des Modells erhöhen.
	 */
	public static ResKey1 ERROR_USAGE_LIMIT_EXHAUSTED__END;

	static {
		initConstants(I18NConstants.class);
	}
}
