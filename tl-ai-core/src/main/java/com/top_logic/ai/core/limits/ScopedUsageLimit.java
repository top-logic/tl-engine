/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.security.AllAgentNames;
import com.top_logic.ai.core.security.AllModelNames;
import com.top_logic.ai.core.security.AllSecurityRoles;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function1;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * A {@link UsageLimit} composed of what it counts separately, whose usage it counts, and over which
 * time.
 *
 * <p>
 * The {@link Config#getRole() role}, {@link Config#getAgent() agent} and {@link Config#getModel()
 * model} filter both sides: the limit applies only to requests that match, and sums only the usage
 * that matches. The role is the exception on the second side, because the recorded usage does not name
 * the roles of its account. A limit for a role therefore counts per account.
 * </p>
 */
@Label("Usage limit")
public class ScopedUsageLimit extends AbstractUsageLimit<ScopedUsageLimit.Config> {

	/**
	 * Configuration options for {@link ScopedUsageLimit}.
	 */
	@TagName("usage-limit")
	@DisplayOrder({
		Config.PER,
		Config.ROLE,
		Config.AGENT,
		Config.MODEL,
		Config.WINDOW,
		Config.HOURS,
		Config.TOKENS,
		Config.MONEY,
	})
	public interface Config extends AbstractUsageLimit.Config<ScopedUsageLimit> {

		/** Configuration property name for {@link #getPer()}. */
		String PER = "per";

		/** Configuration property name for {@link #getRole()}. */
		String ROLE = "role";

		/** Configuration property name for {@link #getAgent()}. */
		String AGENT = "agent";

		/** Configuration property name for {@link #getModel()}. */
		String MODEL = "model";

		/** Configuration property name for {@link #getWindow()}. */
		String WINDOW = "window";

		/** Configuration property name for {@link #getHours()}. */
		String HOURS = "hours";

		/**
		 * What has the ceiling for itself: each account, each agent, each model, or each combination of
		 * the chosen ones.
		 *
		 * <p>
		 * Empty for one ceiling that everything the limit applies to shares.
		 * </p>
		 *
		 * @see #PER
		 */
		@Name(PER)
		@Label("Separately for each")
		@Format(UsageDimension.ListFormat.class)
		@Options(fun = UsageDimension.All.class)
		@Constraint(value = RoleCountsPerAccount.class, args = @Ref(ROLE))
		List<UsageDimension> getPer();

		/**
		 * The role whose holders the limit applies to; empty for every account.
		 *
		 * <p>
		 * The role counts as it is held on the security root when the run starts. The recorded usage does
		 * not say which roles its account held, so a limit for a role has to count
		 * {@link #getPer() separately} for each account.
		 * </p>
		 *
		 * @see #ROLE
		 */
		@Name(ROLE)
		@Label("Role")
		@Nullable
		@Options(fun = RoleOptions.class)
		String getRole();

		/**
		 * The agent the limit applies to; empty for every agent.
		 *
		 * @see #AGENT
		 */
		@Name(AGENT)
		@Label("Agent")
		@Nullable
		@Options(fun = AgentOptions.class)
		String getAgent();

		/**
		 * The model the limit applies to, whichever provider serves it; empty for every model.
		 *
		 * @see #MODEL
		 */
		@Name(MODEL)
		@Label("Model")
		@Nullable
		@Options(fun = ModelOptions.class)
		String getModel();

		/**
		 * The time whose usage counts: the last {@link #getHours() hours}, the current day, or the
		 * current month. Day and month are those of the system time zone.
		 *
		 * @see #WINDOW
		 */
		@Name(WINDOW)
		@Label("Window")
		@Mandatory
		UsageWindow getWindow();

		/**
		 * The length of a rolling window, in hours.
		 *
		 * <p>
		 * Only a rolling window has a length to choose. The hours have no effect on a day or a month.
		 * </p>
		 *
		 * @see #HOURS
		 */
		@Name(HOURS)
		@Label("Hours")
		@IntDefault(24)
		@DynamicMode(fun = HoursMode.class, args = @Ref(WINDOW))
		@Constraint(value = PositiveHours.class, args = @Ref(WINDOW))
		@Constraint(value = HoursWithoutEffect.class, args = @Ref(WINDOW), asWarning = true)
		int getHours();
	}

	private final Set<UsageDimension> _per;

	private final String _role;

	private final String _agent;

	private final String _model;

	/**
	 * Creates a {@link ScopedUsageLimit} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ScopedUsageLimit(InstantiationContext context, Config config) {
		super(context, config);
		_per = Set.copyOf(config.getPer());
		_role = StringServices.nonEmpty(config.getRole());
		_agent = StringServices.nonEmpty(config.getAgent());
		_model = StringServices.nonEmpty(config.getModel());
	}

	@Override
	public UsageSelection selection(UsageRequest request) {
		if (_role != null && !request.heldRoles().contains(_role)) {
			return null;
		}
		if (_agent != null && !_agent.equals(request.agent())) {
			return null;
		}
		if (_model != null && !_model.equals(request.model())) {
			return null;
		}
		boolean perAccount = _per.contains(UsageDimension.ACCOUNT);
		boolean perAgent = _per.contains(UsageDimension.AGENT);
		boolean perModel = _per.contains(UsageDimension.MODEL);
		if (perAccount && request.account() == null || perAgent && request.agent() == null
			|| perModel && request.model() == null) {
			return null;
		}
		return new UsageSelection(
			perAccount ? request.account() : null,
			perAgent ? request.agent() : _agent,
			null,
			perModel ? request.model() : _model);
	}

	@Override
	public Date since(Date now) {
		return getConfig().getWindow().since(now, getConfig().getHours());
	}

	@Override
	public ResKey window() {
		return getConfig().getWindow().label(getConfig().getHours());
	}

	/** The configured element. */
	@Override
	public String toString() {
		Config config = getConfig();
		StringBuilder result = new StringBuilder("<usage-limit");
		append(result, Config.PER, UsageDimension.ListFormat.INSTANCE.getSpecification(config.getPer()));
		append(result, Config.ROLE, config.getRole());
		append(result, Config.AGENT, config.getAgent());
		append(result, Config.MODEL, config.getModel());
		UsageWindow window = config.getWindow();
		append(result, Config.WINDOW, window == null ? null : window.getExternalName());
		if (window == UsageWindow.ROLLING) {
			append(result, Config.HOURS, Integer.toString(config.getHours()));
		}
		append(result, Config.TOKENS, config.getTokens());
		append(result, Config.MONEY, config.getMoney());
		return result.append("/>").toString();
	}

	private static void append(StringBuilder result, String property, Object value) {
		if (value != null && !value.toString().isEmpty()) {
			result.append(' ').append(property).append("=\"").append(value).append('"');
		}
	}

	/** Shows the {@link Config#getHours() hours} of a {@link UsageWindow#ROLLING} window only. */
	public static class HoursMode extends Function1<FieldMode, UsageWindow> {
		@Override
		public FieldMode apply(UsageWindow window) {
			return window == UsageWindow.ROLLING ? FieldMode.ACTIVE : FieldMode.INVISIBLE;
		}
	}

	/** Refuses a {@link UsageWindow#ROLLING} window without a positive number of hours. */
	public static class PositiveHours extends GenericValueDependency<Integer, UsageWindow> {

		/** Creates a {@link PositiveHours}. */
		public PositiveHours() {
			super(Integer.class, UsageWindow.class);
		}

		@Override
		protected void checkValue(PropertyModel<Integer> hours, PropertyModel<UsageWindow> window) {
			if (window.getValue() == UsageWindow.ROLLING && hours.getValue().intValue() <= 0) {
				hours.setProblemDescription(I18NConstants.ERROR_HOURS_NOT_POSITIVE);
			}
		}
	}

	/**
	 * Remarks hours given for a calendar window.
	 *
	 * <p>
	 * No reason to refuse the limit: the hours stay in the configuration when the user changes a
	 * {@link UsageWindow#ROLLING} window to a day, and their field is not shown then.
	 * </p>
	 *
	 * @see HoursMode
	 */
	public static class HoursWithoutEffect extends GenericValueDependency<Integer, UsageWindow> {

		/** Creates a {@link HoursWithoutEffect}. */
		public HoursWithoutEffect() {
			super(Integer.class, UsageWindow.class);
		}

		@Override
		protected void checkValue(PropertyModel<Integer> hours, PropertyModel<UsageWindow> window) {
			UsageWindow value = window.getValue();
			if (hours.isValueSet() && value != null && value != UsageWindow.ROLLING) {
				hours.setProblemDescription(I18NConstants.WARN_HOURS_WITHOUT_EFFECT);
			}
		}
	}

	/**
	 * Refuses a limit for a role that does not count per account.
	 *
	 * <p>
	 * The recorded usage does not name the roles of its account, so the usage of all holders of a role
	 * cannot be summed.
	 * </p>
	 */
	public static class RoleCountsPerAccount extends GenericValueDependency<List<UsageDimension>, String> {

		/** Creates a {@link RoleCountsPerAccount}. */
		@SuppressWarnings({ "unchecked", "rawtypes" })
		public RoleCountsPerAccount() {
			super((Class) List.class, String.class);
		}

		@Override
		protected void checkValue(PropertyModel<List<UsageDimension>> per, PropertyModel<String> role) {
			if (!StringServices.isEmpty(role.getValue()) && !per.getValue().contains(UsageDimension.ACCOUNT)) {
				per.setProblemDescription(I18NConstants.ERROR_ROLE_NOT_PER_ACCOUNT);
			}
		}
	}

	/** The roles to choose from: those of {@link AllSecurityRoles}, and those the limits in effect name. */
	public static class RoleOptions extends AllSecurityRoles {
		@Override
		public List<String> apply() {
			return withConfigured(super.apply(), Config::getRole);
		}
	}

	/** The agents to choose from: those of {@link AllAgentNames}, and those the limits in effect name. */
	public static class AgentOptions extends AllAgentNames {
		@Override
		public List<String> apply() {
			return withConfigured(super.apply(), Config::getAgent);
		}
	}

	/** The models to choose from: those of {@link AllModelNames}, and those the limits in effect name. */
	public static class ModelOptions extends AllModelNames {
		@Override
		public List<String> apply() {
			return withConfigured(super.apply(), Config::getModel);
		}
	}

	/**
	 * The given options and the names the limits in effect use: a name that does not exist any more
	 * stays offered, so that saving the editor does not drop the filter and widen the limit.
	 */
	static List<String> withConfigured(List<String> existing, Function<Config, String> name) {
		Set<String> result = new TreeSet<>(existing);
		for (UsageLimit limit : RunLimitSettings.limits()) {
			if (limit instanceof ScopedUsageLimit scoped) {
				String configured = StringServices.nonEmpty(name.apply(scoped.getConfig()));
				if (configured != null) {
					result.add(configured);
				}
			}
		}
		return new ArrayList<>(result);
	}

}
