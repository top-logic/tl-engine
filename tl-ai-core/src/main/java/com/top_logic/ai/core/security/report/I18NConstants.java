/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;

/**
 * Texts of the reports on the tool access policy.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Provenance: the capability is granted to everyone without being configured.
	 *
	 * @en Granted implicitly, not withholdable
	 * @de Implizit gewährt, nicht entziehbar
	 */
	public static ResKey RULE_IMPLICIT_BASELINE;

	/**
	 * Provenance: the shipped read-only baseline applies because the policy declares none.
	 *
	 * @en Default basic permissions, because the policy declares none
	 * @de Standard-Grundberechtigung, weil die Richtlinie keine eigene festlegt
	 */
	public static ResKey RULE_DEFAULT_BASELINE;

	/**
	 * Provenance: an entry of the policy's declared baseline, which reaches every account.
	 *
	 * @en Basic permissions, granted to every account
	 * @de Grundberechtigung, für jedes Konto gewährt
	 */
	public static ResKey RULE_BASELINE;

	/**
	 * Provenance: a grant of the named role.
	 *
	 * @en Granted by role {0}
	 * @de Berechtigung der Rolle {0}
	 */
	public static ResKey1 RULE_ROLE_GRANT__ROLE;

	/**
	 * Provenance: a grant of the named role that names this single tool instead of a group.
	 *
	 * @en Granted by role {0} for this single tool
	 * @de Berechtigung der Rolle {0} für dieses einzelne Tool
	 */
	public static ResKey1 RULE_ROLE_GRANT_TOOL__ROLE;

	/**
	 * Provenance: an explicit deny of the named role, which wins over every grant.
	 *
	 * @en Forbidden by role {0}. A prohibition always wins.
	 * @de Verbot der Rolle {0}. Ein Verbot gewinnt immer.
	 */
	public static ResKey1 RULE_ROLE_DENY__ROLE;

	/**
	 * Provenance: the background allowlist caps the run.
	 *
	 * @en Capped by the background allowlist
	 * @de Durch die Hintergrund-Zulassungsliste begrenzt
	 */
	public static ResKey RULE_BACKGROUND_CEILING;

	/**
	 * Provenance: the account is an administrator and bypasses the tool layer.
	 *
	 * @en Administrator, bypasses the tool layer
	 * @de Administrator, umgeht die Tool-Ebene
	 */
	public static ResKey RULE_ADMIN_BYPASS;

	/**
	 * Provenance: the tool belongs to no capability group and is therefore denied to everyone.
	 *
	 * @en In no group and granted by name nowhere, so denied to everyone
	 * @de In keiner Gruppe und nirgends namentlich gewährt, daher für alle gesperrt
	 */
	public static ResKey RULE_UNCLASSIFIED;

	/**
	 * Provenance: nothing in the policy grants the capability.
	 *
	 * @en No role grants it
	 * @de Keine Rolle gewährt es
	 */
	public static ResKey RULE_NOT_GRANTED;

	/**
	 * Names the implicit baseline inside a sentence about another rule.
	 *
	 * @en The implicit basic permissions
	 * @de Die implizite Grundberechtigung
	 */
	public static ResKey SUBJECT_IMPLICIT_BASELINE;

	/**
	 * Names the shipped default baseline inside a sentence about another rule.
	 *
	 * @en The default basic permissions
	 * @de Die Standard-Grundberechtigung
	 */
	public static ResKey SUBJECT_DEFAULT_BASELINE;

	/**
	 * Names the declared baseline inside a sentence about another rule.
	 *
	 * @en The basic permissions
	 * @de Die Grundberechtigung
	 */
	public static ResKey SUBJECT_BASELINE;

	/**
	 * Names a role inside a sentence about another rule.
	 *
	 * @en Role {0}
	 * @de Die Rolle {0}
	 */
	public static ResKey1 SUBJECT_ROLE__ROLE;

	/**
	 * Names the administrator status inside a sentence about another rule.
	 *
	 * @en Administrator status
	 * @de Der Administratorstatus
	 */
	public static ResKey SUBJECT_ADMIN;

	/**
	 * What the background allowlist took away, appended to the ceiling's own sentence.
	 *
	 * @en {0} grants it, but a run nobody watches may not use it.
	 * @de {0} gewährt es, aber ein unbeaufsichtigter Lauf darf es nicht.
	 */
	public static ResKey1 CAPPED_ALTHOUGH_GRANTED__SUBJECT;

	/**
	 * What a deny took away, appended to the deny's own sentence.
	 *
	 * @en {0} grants it.
	 * @de {0} gewährt es.
	 */
	public static ResKey1 DENIED_ALTHOUGH_GRANTED__SUBJECT;

	/**
	 * What the administrator bypass covered up, appended to its own sentence.
	 *
	 * @en The policy itself says: {0}.
	 * @de Die Richtlinie selbst sagt: {0}.
	 */
	public static ResKey1 ALLOWED_ALTHOUGH_POLICY__RULE;

	/**
	 * The extra price of changing data through the TL-Script tool, where the account can pay it.
	 *
	 * @en A change with changeData (anything but a dry run) additionally costs data.write, which this account holds
	 * @de Eine Änderung mit changeData (alles außer einem Probelauf) kostet zusätzlich data.write, und das hält dieses Konto
	 */
	public static ResKey SCRIPT_COMMIT_ALLOWED;

	/**
	 * The extra price of changing data through the TL-Script tool, where the account cannot pay it.
	 *
	 * @en A change with changeData (anything but a dry run) additionally costs data.write, which is denied here
	 * @de Eine Änderung mit changeData (alles außer einem Probelauf) kostet zusätzlich data.write, und das ist hier verweigert
	 */
	public static ResKey SCRIPT_COMMIT_DENIED;

	/**
	 * Verdict word for a capability the account may use.
	 *
	 * @en Allowed
	 * @de Gewährt
	 */
	public static ResKey VERDICT_ALLOWED;

	/**
	 * Verdict word for a capability the account may not use.
	 *
	 * @en Denied
	 * @de Verweigert
	 */
	public static ResKey VERDICT_DENIED;

	/**
	 * Group source: the tool declares its capability group itself, in its own code.
	 *
	 * @en declared by the tool
	 * @de vom Tool deklariert
	 */
	public static ResKey GROUP_SOURCE_DECLARED;

	/**
	 * Group source: a group assignment of the policy puts the tool into its group.
	 *
	 * @en assigned by the policy
	 * @de per Richtlinie zugeordnet
	 */
	public static ResKey GROUP_SOURCE_CONFIGURED;

	/**
	 * Group source: nothing classified the tool, which is why nobody but an administrator reaches it.
	 *
	 * @en assigned nowhere, denied to everyone
	 * @de nirgends zugeordnet, für alle gesperrt
	 */
	public static ResKey GROUP_SOURCE_NONE;

	/**
	 * The capability group of a tool that has none.
	 *
	 * @en NO GROUP
	 * @de KEINE GRUPPE
	 */
	public static ResKey GROUP_NONE;

	/**
	 * Risk marker of a capability whose tools can express any other capability.
	 *
	 * @en privileged
	 * @de privilegiert
	 */
	public static ResKey RISK_PRIVILEGED;

	/**
	 * Risk marker of a capability whose tools send data out of the application.
	 *
	 * @en sends data outward
	 * @de sendet Daten nach außen
	 */
	public static ResKey RISK_EGRESS;

	/**
	 * Risk marker of a capability every account holds whether or not it is configured.
	 *
	 * @en granted implicitly
	 * @de implizit gewährt
	 */
	public static ResKey RISK_IMPLICIT;

	/**
	 * Reachability of a tool that every account reaches through the baseline.
	 *
	 * @en everyone (baseline)
	 * @de alle (Grundberechtigung)
	 */
	public static ResKey REACHABLE_EVERYONE;

	/**
	 * Reachability of a tool that no configured role and no baseline reaches.
	 *
	 * @en nobody
	 * @de niemand
	 */
	public static ResKey REACHABLE_NOBODY;

	/**
	 * The run mode with a user who can answer an approval prompt.
	 *
	 * @en interactive
	 * @de interaktiv
	 */
	public static ResKey MODE_INTERACTIVE;

	/**
	 * The run mode with nobody to answer an approval prompt.
	 *
	 * @en background (unattended)
	 * @de Hintergrund (unbeaufsichtigt)
	 */
	public static ResKey MODE_BACKGROUND;

	/**
	 * How a hypothetical role is offered in the account picker.
	 *
	 * @en Anybody holding {0}
	 * @de Wer {0} hält
	 */
	public static ResKey1 SUBJECT_ROLE_OPTION__ROLE;

	/**
	 * The roles the chosen account holds on the security root, shown next to the picker.
	 *
	 * @en Roles on the security root: {0}
	 * @de Rollen auf der Sicherheits-Wurzel: {0}
	 */
	public static ResKey1 HELD_ROLES__ROLES;

	/**
	 * Shown for an account that holds no role at all beyond what every account holds.
	 *
	 * @en No role on the security root. Only the basic permissions apply.
	 * @de Keine Rolle auf der Sicherheits-Wurzel. Es gilt nur die Grundberechtigung.
	 */
	public static ResKey HELD_ROLES_NONE;

	/**
	 * The banner an administrator account needs, because its rows prove nothing about the policy.
	 *
	 * @en Administrators bypass the tool layer, so {0} reaches every tool. Check the policy with a
	 *     non-administrator account.
	 * @de Administratoren umgehen die Tool-Ebene, daher erreicht {0} jedes Tool. Prüfen Sie die Richtlinie
	 *     mit einem Konto ohne Administratorrechte.
	 */
	public static ResKey1 ADMIN_BANNER__ACCOUNT;

	/**
	 * The sentence that keeps the view from being read as an answer about data.
	 *
	 * @en This view shows the tool layer only. Which data an allowed call then sees is decided by the
	 *     model access rights.
	 * @de Diese Ansicht zeigt nur die Tool-Ebene. Welche Daten ein erlaubter Aufruf dann sieht,
	 *     entscheiden die Modellrechte.
	 */
	public static ResKey LAYER_ONE_ONLY_NOTE;

	/**
	 * What an unattended run is, where the mode toggle is.
	 *
	 * @en An unattended run has nobody to answer an approval prompt, so every call counts as approved. The
	 *     background allowlist is what caps it, administrators included.
	 * @de Ein unbeaufsichtigter Lauf hat niemanden, der eine Bestätigung beantworten kann, daher gilt
	 *     jeder Aufruf als genehmigt. Begrenzt wird er durch die Hintergrund-Zulassungsliste, auch für
	 *     Administratoren.
	 */
	public static ResKey BACKGROUND_MODE_NOTE;

	/**
	 * The cross-layer warning about a role with data capabilities and no model access rights.
	 *
	 * @en Role {0} holds {1}, but appears in no Read, Write or Create grant of the model access
	 *     rights: its data tools will see nothing and change nothing, and a refused read comes back
	 *     empty rather than as an error.
	 * @de Die Rolle {0} hält {1}, kommt aber in keinem Read-, Write- oder Create-Grant der
	 *     Modellrechte vor: Ihre Daten-Tools sehen nichts und ändern nichts, und eine
	 *     verweigerte Leseoperation liefert ein leeres Ergebnis statt eines Fehlers.
	 */
	public static ResKey2 WARN_DATA_ROLE_WITHOUT_MODEL_RIGHTS__ROLE_GROUPS;

	/**
	 * The cross-layer warning about a role with data capabilities and no model access rights, in an
	 * application whose model access rights mark types or modules as without security.
	 *
	 * @en Role {0} holds {1}, but appears in no Read, Write or Create grant of the model access
	 *     rights: its data tools reach only what is marked without security ({2}) and see nothing
	 *     and change nothing elsewhere, and a refused read comes back empty rather than as an
	 *     error.
	 * @de Die Rolle {0} hält {1}, kommt aber in keinem Read-, Write- oder Create-Grant der
	 *     Modellrechte vor: Ihre Daten-Tools erreichen nur, was ohne Sicherheit markiert ist ({2}),
	 *     und sehen und ändern sonst nichts, und eine verweigerte Leseoperation liefert ein leeres
	 *     Ergebnis statt eines Fehlers.
	 */
	public static ResKey3 WARN_DATA_ROLE_ONLY_WITHOUT_SECURITY__ROLE_GROUPS_PARTS;

	/**
	 * The cross-layer warning about a role nobody can hold where tool access reads roles.
	 *
	 * @en Role {0} is granted tools, but no role rule of this application can produce it on the security
	 *     root. Its permissions reach nobody.
	 * @de Der Rolle {0} sind Tools gewährt, aber keine Rollenregel dieser Anwendung kann sie auf der
	 *     Sicherheits-Wurzel erzeugen. Ihre Berechtigungen erreichen niemanden.
	 */
	public static ResKey1 WARN_ROLE_UNREACHABLE_ON_ROOT__ROLE;

	/**
	 * Shown instead of the rows while the tool access service is not running.
	 *
	 * @en The agent tool access service is not running, so there is no policy to report on.
	 * @de Der Zugangsdienst für KI-Tools läuft nicht, daher gibt es keine Richtlinie zu berichten.
	 */
	public static ResKey SERVICE_NOT_RUNNING;

	/**
	 * Role group of the picker: the roles of this application.
	 *
	 * @en Application roles
	 * @de Anwendungsrollen
	 */
	public static ResKey ROLE_KIND_APPLICATION;

	/**
	 * Role group of the picker: roles of the framework whose meaning has to be known.
	 *
	 * @en Framework role
	 * @de Framework-Rolle
	 */
	public static ResKey ROLE_KIND_FRAMEWORK;

	/**
	 * Role group of the picker: roles a tool grant does nothing for.
	 *
	 * @en Internal role, reaches no account
	 * @de Interne Rolle, erreicht kein Konto
	 */
	public static ResKey ROLE_KIND_INTERNAL;

	/**
	 * Marks a tool description that is the text the language model is given rather than an
	 * administrator-facing one.
	 *
	 * @en (Description for the model, EN) {0}
	 * @de (Beschreibung für das Modell, EN) {0}
	 */
	/*
	 * The marker comes first because the cell it lands in truncates: appended, it is the part a reader
	 * never sees, which is the opposite of what marking a fallback is for.
	 */
	public static ResKey1 DESCRIPTION_FROM_MODEL__TEXT;

	/**
	 * Why an agent this account is permitted still cannot run for it.
	 *
	 * <p>
	 * The row of an agent whose <em>own</em> model, or one of whose own MCP servers, a role of this
	 * account forbids. The agent section permits it and another section stops it, so its row says
	 * which name and which role rather than repeating the agent rule that did let it through.
	 * </p>
	 *
	 * @en The agent {0} cannot run for this account: it uses {1} itself, which the role {2} forbids.
	 * @de Der Agent {0} kann für dieses Konto nicht laufen: Er verwendet selbst {1}, und das ist für
	 *     die Rolle {2} ausgeschlossen.
	 */
	public static ResKey3 AGENT_USES_DENIED__AGENT_NAME_ROLE;

	/**
	 * Why a stored agent that this account is permitted cannot run for it.
	 *
	 * <p>
	 * The row of a stored agent that the account may not read. The agent section permits it, but the
	 * model rights hide it: no run, menu or list of the account knows it.
	 * </p>
	 *
	 * @en The agent {0} does not exist for this account: it is a stored agent that the account may not
	 *     read.
	 * @de Den Agenten {0} gibt es für dieses Konto nicht: Er ist ein gespeicherter Agent, den das Konto
	 *     nicht lesen darf.
	 */
	public static ResKey1 AGENT_NOT_READABLE__AGENT_NAME;

	/**
	 * Heading of the agent rows of the effective-access table, and of the agent section of the editor.
	 *
	 * @en Agents
	 * @de Agenten
	 * @tooltip Which agents this account may run.
	 */
	public static ResKey SECTION_AGENT_ACCESS;

	/**
	 * Heading of the model rows of the effective-access table, and of the model section of the editor.
	 *
	 * @en Models
	 * @de Modelle
	 * @tooltip Which language models this account may choose for a single request.
	 */
	public static ResKey SECTION_MODEL_ACCESS;

	/**
	 * Heading of the MCP rows of the effective-access table, and of the MCP section of the editor.
	 *
	 * @en MCP servers
	 * @de MCP-Server
	 * @tooltip Which MCP servers this account may attach to a single request.
	 */
	public static ResKey SECTION_MCP_ACCESS;

	/**
	 * What a section says when the application has none of what it decides about.
	 *
	 * @en None configured
	 * @de Keine konfiguriert
	 */
	public static ResKey SECTION_SUMMARY_NONE_CONFIGURED;

	/**
	 * How much of one section an account reaches.
	 *
	 * @en {0} of {1} reachable
	 * @de {0} von {1} erreichbar
	 */
	public static ResKey2 SECTION_SUMMARY__ALLOWED_TOTAL;

	/**
	 * Why an agent, a model or a server is reachable: a role of this account permits it.
	 *
	 * @en Permitted by the role {0}.
	 * @de Durch die Rolle {0} erlaubt.
	 */
	public static ResKey1 ALLOWED_BY_ROLE__ROLE;

	/**
	 * Why an agent, a model or a server is reachable: nothing restricts it.
	 *
	 * @en Permitted by the default of this section.
	 * @de Durch die Voreinstellung dieses Abschnitts erlaubt.
	 */
	public static ResKey ALLOWED_BY_SECTION_DEFAULT;

	/**
	 * Why a model or a server is reachable: it is what the agent itself uses, which is not a choice.
	 *
	 * @en The agent uses this itself, so choosing it takes no permission.
	 * @de Der Agent verwendet dies selbst; es zu wählen erfordert daher keine Erlaubnis.
	 */
	public static ResKey ALLOWED_BY_THE_AGENT;

	/**
	 * The note under the effective-access table about what the three run sections do not say.
	 *
	 * @en Which agent, model and MCP server a request may name is decided before the run starts;
	 *     these rows say nothing about what the run may then do, which is the table above.
	 * @de Welchen Agenten, welches Modell und welchen MCP-Server eine Anfrage nennen darf, wird vor
	 *     dem Lauf entschieden; diese Zeilen sagen nichts darüber, was der Lauf danach tun darf - das
	 *     steht in der Tabelle darüber.
	 */
	public static ResKey RUN_SECTIONS_NOTE;

	static {
		initConstants(I18NConstants.class);
	}

}
