/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.security.layout;

import static com.top_logic.layout.basic.fragments.FormFragments.*;
import static com.top_logic.layout.basic.fragments.Fragments.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.ai.core.security.report.ToolAccessLabels;
import com.top_logic.ai.core.security.report.EffectiveAccessRow;
import com.top_logic.ai.core.security.report.I18NConstants;
import com.top_logic.ai.core.security.report.EffectiveAccessReport;
import com.top_logic.ai.core.security.report.AccessNote;
import com.top_logic.ai.core.security.report.AccessSubject;
import com.top_logic.ai.core.security.report.RunMode;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.basic.AbstractConstantControl;
import com.top_logic.layout.basic.FragmentControl;
import com.top_logic.layout.form.component.FormComponent;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.TreeTableField;
import com.top_logic.layout.form.tag.TableTag;
import com.top_logic.layout.structure.ControlRepresentable;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.tree.model.DefaultTreeTableModel;
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableBuilder;
import com.top_logic.layout.tree.model.DefaultTreeTableModel.DefaultTreeTableNode;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;

/*
 * PR #306 ("Explain the agent tool access policy in an administration view"). No issue tracks it.
 *
 * The class comment below is exported to META-INF/messages_*.properties by the build's doclet and shown
 * as this component's tooltip in the layout editor, so it is written for an administrator and stays
 * short - TestConfigPresentation enforces a length limit on everything under this package prefix.
 * The design notes live here, where the doclet does not export them.
 *
 * Why a component of its own rather than a table with a selection master: the answer depends on two
 * inputs at once (who, and in which run mode), the second of which is not an object any table could
 * select, and the rows are recomputed from both. Keeping the two inputs as component state and
 * rebuilding the form on a change is the simplest thing that keeps the table, the header line and the
 * footer warnings from ever disagreeing about which account they describe.
 *
 * Read-only throughout, and every verdict comes from EffectiveAccessReport, which asks the enforcement
 * path - so the view cannot claim an access a real run would be refused, and cannot change
 * anything either. The policy itself is still edited in the service editor.
 */

/**
 * Shows what one account or role may call, and which rule of the policy decided.
 *
 * <p>
 * Read-only, and the one view that answers for the <em>running</em> service: what is saved but not yet
 * in effect is not shown here. The policy itself is written on the Richtlinie tab.
 * </p>
 *
 * @see ToolAccessPolicyComponent
 * @see ToolCatalogModelBuilder
 */
public class EffectiveToolAccessComponent extends FormComponent implements ControlRepresentable {

	/** Name of the account/role selection field. */
	public static final String FIELD_SUBJECT = "subject";

	/** Name of the run-mode selection field. */
	public static final String FIELD_MODE = "mode";

	/** Name of the tree table holding the capability rows. */
	public static final String FIELD_ROWS = "rows";

	/**
	 * Configuration options for {@link EffectiveToolAccessComponent}.
	 */
	public interface Config extends FormComponent.Config {

		@Override
		@ClassDefault(EffectiveToolAccessComponent.class)
		Class<? extends LayoutComponent> getImplementationClass();
	}

	/** The account or role being asked about. */
	private AccessSubject _subject;

	private RunMode _mode = RunMode.INTERACTIVE;

	/** The answer shown, <code>null</code> before it is computed and while the service is not running. */
	private EffectiveAccessReport _report;

	private Control _renderingControl;

	/** The policy the rows were computed from, to notice a service restart. */
	private ToolAccessPolicy _shownPolicy;

	/** The line naming the roles the chosen subject holds; repainted when the subject changes. */
	private DynamicFragment _subjectInfo;

	/** The notes under the table; repainted when the subject or the run mode changes. */
	private DynamicFragment _footer;

	/**
	 * Creates an {@link EffectiveToolAccessComponent} from configuration.
	 */
	@CalledByReflection
	public EffectiveToolAccessComponent(InstantiationContext context, Config config)
			throws ConfigurationException {
		super(context, config);
	}

	@Override
	protected boolean supportsInternalModel(Object object) {
		// The view is about the policy in effect and about a subject chosen inside it; there is no
		// business object it could be opened on.
		return object == null;
	}

	@Override
	public FormContext createFormContext() {
		FormContext context = new FormContext(this);
		context.addMember(createSubjectField());
		context.addMember(createModeField());
		context.addMember(createRowsField());
		return context;
	}

	/**
	 * Recomputes everything below the two inputs after one of them changed.
	 *
	 * <p>
	 * Three things depend on both inputs and on nothing else: the rows, the line naming the roles, and
	 * which cross-layer warnings are worth showing. All three are updated together and from the same
	 * evaluation, so that the table and the sentences under it can never describe two different
	 * accounts.
	 * </p>
	 */
	private void rebuild() {
		_report = null;
		FormContext context = getFormContext();
		if (context != null && context.hasMember(FIELD_ROWS)) {
			((TreeTableField) context.getMember(FIELD_ROWS)).setTree(buildTree());
		}
		if (_subjectInfo != null) {
			_subjectInfo.requestRepaint();
		}
		if (_footer != null) {
			_footer.requestRepaint();
		}
	}

	/**
	 * Recomputes the answer when the policy the running service applies has changed.
	 *
	 * <p>
	 * The rows are a snapshot, and the policy that service applies changes while this view exists - the
	 * Richtlinie tab restarts the service. Without this, an administrator who applies a change, restarts
	 * the service and comes back here reads the answer from before the restart, which is the one thing
	 * this view must never show. Conditional rather than unconditional so that switching tabs does not
	 * collapse the rows a reader had expanded.
	 * </p>
	 */
	@Override
	protected void becomingVisible() {
		super.becomingVisible();
		ToolAccessPolicy running = AiToolAccessService.Module.INSTANCE.isActive()
			? AiToolAccessService.policy() : null;
		if (_shownPolicy != running) {
			// Identity, not equality: restarting the service is what replaces the item, and a policy
			// that was rewritten to the same content answers the same way anyway.
			_shownPolicy = running;
			rebuild();
		}
	}

	@Override
	protected void installFormContext(FormContext newFormContext) {
		super.installFormContext(newFormContext);
		// The rendering control wraps the fields of the form context that is being replaced.
		_renderingControl = null;
	}

	@Override
	public Control getRenderingControl() {
		if (_renderingControl == null) {
			_renderingControl = new FragmentControl(view());
		}
		return _renderingControl;
	}

	/**
	 * The whole view: what it answers, the two inputs, the rows, and the notes that keep the rows from
	 * being over-read.
	 */
	private HTMLFragment view() {
		FormContext context = getFormContext();
		if (!AiToolAccessService.Module.INSTANCE.isActive()) {
			return div("aiSecurityView", p(message(I18NConstants.SERVICE_NOT_RUNNING)));
		}
		_subjectInfo = new DynamicFragment("aiSecuritySubjectInfo", () -> text(subjectInfo()));
		_footer = new DynamicFragment("aiSecurityFooter", this::footer);
		return div("aiSecurityView",
			div("aiSecurityInputs",
				labelWithColon(context.getMember(FIELD_SUBJECT)),
				value(context.getMember(FIELD_SUBJECT)),
				labelWithColon(context.getMember(FIELD_MODE)),
				value(context.getMember(FIELD_MODE)),
				_subjectInfo),
			div("aiSecurityRows",
				TableTag.createTableControl((TreeTableField) context.getMember(FIELD_ROWS))),
			_footer);
	}

	/** The roles the chosen subject holds, next to the picker. */
	private String subjectInfo() {
		EffectiveAccessReport report = report();
		return report == null ? "" : ToolAccessLabels.heldRoles(report.roleNames());
	}

	/**
	 * The notes under the table: what this view does not answer, what the chosen mode means, and the
	 * cross-layer warnings that would otherwise only ever reach the boot log.
	 */
	private HTMLFragment footer() {
		List<HTMLFragment> notes = new ArrayList<>();
		EffectiveAccessReport report = report();
		if (report != null) {
			for (AccessNote note : report.notes()) {
				notes.add(div(note.warning() ? "aiSecurityWarning" : "aiSecurityNote", message(note.message())));
			}
		}
		return concat(notes.toArray(new HTMLFragment[notes.size()]));
	}

	/** The report on the chosen subject and run mode, <code>null</code> while the service is not running. */
	private EffectiveAccessReport report() {
		if (_report == null) {
			_report = EffectiveAccessReport.of(_subject, _mode);
		}
		return _report;
	}

	private SelectField createSubjectField() {
		List<AccessSubject> options = AccessSubject.all();

		SelectField field = FormFactory.newSelectField(FIELD_SUBJECT, options, false,
			currentSubject(options), true, false, null);
		field.setOptionLabelProvider(SUBJECT_LABELS);
		field.addValueListener((changed, oldValue, newValue) -> {
			_subject = newValue instanceof List<?> list && !list.isEmpty() ? (AccessSubject) list.get(0) : null;
			rebuild();
		});
		return field;
	}

	/**
	 * The subject to preselect: the one already chosen, or the first option so that the view answers
	 * something the moment it opens.
	 */
	private List<AccessSubject> currentSubject(List<AccessSubject> options) {
		if (_subject == null && !options.isEmpty()) {
			_subject = options.get(0);
		}
		return _subject == null ? List.of() : List.of(_subject);
	}

	private SelectField createModeField() {
		SelectField field = FormFactory.newSelectField(FIELD_MODE,
			List.of(RunMode.values()), false, List.of(_mode),
			true, false, null);
		field.setOptionLabelProvider(MODE_LABELS);
		field.addValueListener((changed, oldValue, newValue) -> {
			_mode = newValue instanceof List<?> list && !list.isEmpty() ? (RunMode) list.get(0) : RunMode.INTERACTIVE;
			rebuild();
		});
		return field;
	}

	/**
	 * The rows: one node per capability group, its tools as children, and the unclassified tools as
	 * rows of their own.
	 */
	private TreeTableField createRowsField() {
		return FormFactory.newTreeTableField(FIELD_ROWS, buildTree());
	}

	/** The rows for the currently chosen subject and run mode. */
	private DefaultTreeTableModel buildTree() {
		TableConfiguration config =
			TableConfigurationFactory.build(lookupTableConfigurationBuilder(FIELD_ROWS));
		DefaultTreeTableModel tree = new DefaultTreeTableModel(new DefaultTreeTableBuilder(),
			"aiSecurityRoot", new ArrayList<>(config.getDefaultColumns()), config);
		tree.setRootVisible(false);

		EffectiveAccessReport report = report();
		if (report != null) {
			fill(tree.getRoot(), report.rows());
		}
		return tree;
	}

	private static void fill(DefaultTreeTableNode parent, List<EffectiveAccessRow> rows) {
		for (EffectiveAccessRow row : rows) {
			fill(parent.createChild(row), row.children());
		}
	}

	/** How an account or a role is offered in the picker. */
	private static final LabelProvider SUBJECT_LABELS =
		model -> model instanceof AccessSubject subject ? ToolAccessLabels.subject(subject) : String.valueOf(model);

	/**
	 * A block of the view that is recomputed and repainted when one of the two inputs changes.
	 *
	 * <p>
	 * Needed because the surrounding view is written once: a plain fragment has no identity in the
	 * page and therefore cannot be replaced. Only the blocks that actually depend on the inputs carry
	 * one.
	 * </p>
	 */
	private static final class DynamicFragment extends AbstractConstantControl {

		private final String _cssClass;

		private final Supplier<HTMLFragment> _content;

		DynamicFragment(String cssClass, Supplier<HTMLFragment> content) {
			_cssClass = cssClass;
			_content = content;
		}

		@Override
		protected void internalWrite(DisplayContext context, TagWriter out) throws IOException {
			out.beginBeginTag(DIV);
			writeControlAttributes(context, out);
			out.endBeginTag();
			_content.get().write(context, out);
			out.endTag(DIV);
		}

		@Override
		protected String getTypeCssClass() {
			return _cssClass;
		}
	}

	/** How the two run modes are offered. */
	private static final LabelProvider MODE_LABELS =
		model -> model instanceof RunMode mode ? ToolAccessLabels.runMode(mode) : String.valueOf(model);

}
