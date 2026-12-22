/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.view;

import java.awt.Color;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.HtmlResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.format.ColorConfigFormat;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.annotation.Code;
import com.top_logic.layout.form.values.edit.annotation.CodeLanguage;
import com.top_logic.layout.form.values.edit.annotation.CommonMark;
import com.top_logic.layout.form.values.edit.annotation.Html;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.label.ClassLabelProvider;
import com.top_logic.util.Resources;

/**
 * Self-contained sample configuration edited by the config-editor demo.
 *
 * <p>
 * Exercises a spread of property kinds (text, multi-line text, {@link CommonMark} text, JSON
 * source code, HTML text, number, boolean, enumeration, a date with its time of day, a nested
 * item, a nested item displayed without a group, a list of items, an array of items, a map of
 * items, a list of plain strings written as one comma separated text, a duration, a
 * {@link ResKey}, and an internationalized HTML text as an {@link Html} {@link ResKey} and as an
 * {@link HtmlResKey}) so the React configuration editor renders each editor variant.
 * </p>
 *
 * <p>
 * Polymorphic values are created by picking one of the options of their property, and keep the
 * type they were created as: a list of {@link Shape}s of several types, a map of
 * {@link Channel}s created from {@link ChannelPreset presets} or as custom entries of one of the
 * channel types, and a single {@link ScheduleConfig schedule} whose implementation is picked.
 * </p>
 */
public interface DemoEditorConfig extends ConfigurationItem {

	/** Configuration name for the value of {@link #getTitle()}. */
	String TITLE = "title";

	/** Configuration name for the value of {@link #getDescription()}. */
	String DESCRIPTION = "description";

	/** Configuration name for the value of {@link #getNotes()}. */
	String NOTES = "notes";

	/** Configuration name for the value of {@link #getSettings()}. */
	String SETTINGS = "settings";

	/** Configuration name for the value of {@link #getContent()}. */
	String CONTENT = "content";

	/** Configuration name for the value of {@link #getSourceContent()}. */
	String SOURCE_CONTENT = "sourceContent";

	/** Configuration name for the value of {@link #getCount()}. */
	String COUNT = "count";

	/** Configuration name for the value of {@link #isEnabled()}. */
	String ENABLED = "enabled";

	/** Configuration name for the value of {@link #getPriority()}. */
	String PRIORITY = "priority";

	/** Configuration name for the value of {@link #getDueDate()}. */
	String DUE_DATE = "dueDate";

	/** Configuration name for the value of {@link #getAddress()}. */
	String ADDRESS = "address";

	/** Configuration name for the value of {@link #getBillingAddress()}. */
	String BILLING_ADDRESS = "billingAddress";

	/** Configuration name for the value of {@link #getItems()}. */
	String ITEMS = "items";

	/** Configuration name for the value of {@link #getSummary()}. */
	String SUMMARY = "summary";

	/** Configuration name for the value of {@link #getIntro()}. */
	String INTRO = "intro";

	/** Configuration name for the value of {@link #getLegalNotice()}. */
	String LEGAL_NOTICE = "legalNotice";

	/** Configuration name for the value of {@link #getShippingAddresses()}. */
	String SHIPPING_ADDRESSES = "shippingAddresses";

	/** Configuration name for the value of {@link #getCatalog()}. */
	String CATALOG = "catalog";

	/** Configuration name for the value of {@link #getTags()}. */
	String TAGS = "tags";

	/** Configuration name for the value of {@link #getTimeout()}. */
	String TIMEOUT = "timeout";

	/** Configuration name for the value of {@link #getOwner()}. */
	String OWNER = "owner";

	/** Configuration name for the value of {@link #getIcon()}. */
	String ICON = "icon";

	/** Configuration name for the value of {@link #getShapes()}. */
	String SHAPES = "shapes";

	/** Configuration name for the value of {@link #getChannels()}. */
	String CHANNELS = "channels";

	/** Configuration name for the value of {@link #getSchedule()}. */
	String SCHEDULE = "schedule";

	/**
	 * Priority classifier for {@link DemoEditorConfig#getPriority()}.
	 */
	enum Priority {
		/** Lowest priority. */
		LOW,

		/** Default priority. */
		MEDIUM,

		/** Highest priority. */
		HIGH;
	}

	/**
	 * A free-text title, required to save the configuration.
	 */
	@Name(TITLE)
	@Mandatory
	String getTitle();

	/**
	 * A longer free-text description spanning several lines.
	 *
	 * <p>
	 * The {@link MultiLine} annotation makes the property a text area rather than the single-line
	 * input of {@link #getTitle()}.
	 * </p>
	 */
	@Name(DESCRIPTION)
	@MultiLine
	String getDescription();

	/**
	 * Notes written in <i>CommonMark</i> syntax.
	 *
	 * <p>
	 * The {@link CommonMark} annotation makes the property a text area while the form is edited,
	 * and displays the formatted text while it is not.
	 * </p>
	 */
	@Name(NOTES)
	@CommonMark
	@MultiLine(rows = 4)
	String getNotes();

	/**
	 * Settings written as a <i>JSON</i> object.
	 *
	 * <p>
	 * The {@link Code} annotation makes the property a code editor for <i>JSON</i>.
	 * </p>
	 */
	@Name(SETTINGS)
	@Code(language = CodeLanguage.JSON)
	String getSettings();

	/**
	 * Formatted content written as HTML.
	 *
	 * <p>
	 * The {@link Html} annotation makes the property a WYSIWYG editor while the form is edited,
	 * and displays the formatted text while it is not.
	 * </p>
	 */
	@Name(CONTENT)
	@Html
	String getContent();

	/**
	 * Formatted content whose HTML source can be edited as well.
	 *
	 * <p>
	 * The <code>macro</code> feature set of the {@link Html} annotation adds a button to the
	 * WYSIWYG editor switching to the HTML source.
	 * </p>
	 */
	@Name(SOURCE_CONTENT)
	@Html(features = "macro")
	String getSourceContent();

	/**
	 * A bounded item count.
	 *
	 * <p>
	 * A count of zero or less is questioned but not refused: the {@link Positive} constraint is
	 * declared as a warning, so the demo has a warning to show next to the violation of
	 * {@link #getOwner()} once a count of zero is entered.
	 * </p>
	 */
	@Name(COUNT)
	@IntDefault(1)
	@Constraint(value = Positive.class, asWarning = true)
	int getCount();

	/**
	 * Whether the configuration is active.
	 */
	@Name(ENABLED)
	boolean isEnabled();

	/**
	 * The selected priority.
	 */
	@Name(PRIORITY)
	Priority getPriority();

	/**
	 * The point in time by which the configuration must be in effect, a date together with its
	 * time of day.
	 */
	@Name(DUE_DATE)
	Date getDueDate();

	/**
	 * A nested address rendered as a monomorphic item in a group of its own.
	 */
	@Name(ADDRESS)
	@ItemDefault
	@ItemDisplay(ItemDisplayType.MONOMORPHIC)
	Address getAddress();

	/**
	 * The address to send invoices to.
	 *
	 * <p>
	 * The {@link Inline} annotation displays the street and city of this address as fields of the
	 * form itself, unlike the group of {@link #getAddress()}.
	 * </p>
	 */
	@Name(BILLING_ADDRESS)
	@ItemDefault
	@Inline
	Address getBillingAddress();

	/**
	 * A list of named items with quantities.
	 */
	@Name(ITEMS)
	@Key(Item.NAME)
	List<Item> getItems();

	/**
	 * A localized one-line summary, edited per language.
	 */
	@Name(SUMMARY)
	ResKey getSummary();

	/**
	 * A localized introduction in HTML, a {@link ResKey} annotated with {@link Html}.
	 */
	@Name(INTRO)
	@Html
	ResKey getIntro();

	/**
	 * A localized legal notice, an {@link HtmlResKey}: HTML by its value type.
	 */
	@Name(LEGAL_NOTICE)
	HtmlResKey getLegalNotice();

	/**
	 * The addresses to ship to, an array of {@link Address} rather than a {@link List}.
	 */
	@Name(SHIPPING_ADDRESSES)
	Address[] getShippingAddresses();

	/**
	 * The items on offer, indexed by name, a {@link Map} rather than the {@link List} of
	 * {@link #getItems()}.
	 */
	@Name(CATALOG)
	@Key(Item.NAME)
	Map<String, Item> getCatalog();

	/**
	 * Keywords describing this configuration, written as a single comma separated text.
	 *
	 * <p>
	 * A {@link List} of plain values with a {@link Format} of its own is not a collection of
	 * entries to be edited one by one - the format turns the whole list into one text and back, so
	 * it is a single input, not the collection editor {@link #getItems()} gets. That is what
	 * {@link CommaSeparatedStrings} does here: the property is edited as {@code "red, green,
	 * blue"}.
	 * </p>
	 */
	@Name(TAGS)
	@Format(CommaSeparatedStrings.class)
	List<String> getTags();

	/**
	 * How long to wait before giving up, written as a duration such as {@code "5h 10min"} or
	 * {@code "22ms"}.
	 *
	 * <p>
	 * The value is a plain millisecond count; {@link MillisFormat} is what turns it into something
	 * readable and back. Unlike every other format in this configuration, this one can <em>reject</em>
	 * what is typed - an unknown unit or a text that is no duration at all - which is what makes it
	 * the demo's example of a format error being reported at the field.
	 * </p>
	 */
	@Name(TIMEOUT)
	@Format(MillisFormat.class)
	@LongDefault(0L)
	long getTimeout();

	/**
	 * Who is responsible - mandatory, so applying an empty one is refused and the demo has a
	 * violation to show.
	 */
	@Name(OWNER)
	@Mandatory
	String getOwner();

	/**
	 * The icon standing for this configuration - picked from the theme's icons, the way an icon
	 * model attribute is, rather than typed as its encoded form.
	 */
	@Name(ICON)
	ThemeImage getIcon();

	/**
	 * The shapes of a drawing, each of one of several types with properties of its own.
	 *
	 * <p>
	 * The options are the configuration types specializing {@link Shape}. A shape has no title of
	 * its own, so each entry is headed by its type.
	 * </p>
	 */
	@Name(SHAPES)
	List<Shape> getShapes();

	/**
	 * The channels notifications are sent through, indexed by name.
	 *
	 * <p>
	 * The options are not types alone: besides one option for a custom channel of each channel
	 * type, there are {@link ChannelPreset presets}, which {@link ChannelPresetMapping} turns into
	 * prefilled channels - name included - and which {@link ChannelOptionLabels} labels.
	 * </p>
	 */
	@Name(CHANNELS)
	@Key(Channel.NAME)
	@Options(fun = ChannelOptions.class, mapping = ChannelPresetMapping.class)
	@OptionLabels(ChannelOptionLabels.class)
	Map<String, Channel> getChannels();

	/**
	 * When reminders are sent, by one of several implementations of {@link Schedule}.
	 */
	@Name(SCHEDULE)
	ScheduleConfig<?> getSchedule();

	/**
	 * A postal address.
	 */
	interface Address extends ConfigurationItem {

		/** Configuration name for the value of {@link #getStreet()}. */
		String STREET = "street";

		/** Configuration name for the value of {@link #getCity()}. */
		String CITY = "city";

		/**
		 * The street including house number.
		 */
		@Name(STREET)
		String getStreet();

		/**
		 * The city.
		 */
		@Name(CITY)
		String getCity();
	}

	/**
	 * A named item with a quantity.
	 */
	interface Item extends ConfigurationItem {

		/** Configuration name for the value of {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for the value of {@link #getQuantity()}. */
		String QUANTITY = "quantity";

		/**
		 * The item name.
		 */
		@Name(NAME)
		String getName();

		/**
		 * The item quantity.
		 */
		@Name(QUANTITY)
		int getQuantity();
	}

	/**
	 * A shape of a drawing.
	 */
	@Abstract
	interface Shape extends ConfigurationItem {

		/** Configuration name for the value of {@link #getColor()}. */
		String COLOR = "color";

		/**
		 * The color the shape is filled with.
		 */
		@Name(COLOR)
		@Format(ColorConfigFormat.class)
		Color getColor();
	}

	/**
	 * A circle.
	 */
	interface Circle extends Shape {

		/** Configuration name for the value of {@link #getRadius()}. */
		String RADIUS = "radius";

		/**
		 * The radius of the circle.
		 */
		@Name(RADIUS)
		@IntDefault(10)
		int getRadius();
	}

	/**
	 * A rectangle.
	 */
	interface Rectangle extends Shape {

		/** Configuration name for the value of {@link #getWidth()}. */
		String WIDTH = "width";

		/** Configuration name for the value of {@link #getHeight()}. */
		String HEIGHT = "height";

		/**
		 * The width of the rectangle.
		 */
		@Name(WIDTH)
		@IntDefault(20)
		int getWidth();

		/**
		 * The height of the rectangle.
		 */
		@Name(HEIGHT)
		@IntDefault(10)
		int getHeight();
	}

	/**
	 * A text label placed in the drawing.
	 */
	interface TextLabel extends Shape {

		/** Configuration name for the value of {@link #getText()}. */
		String TEXT = "text";

		/**
		 * The text shown.
		 */
		@Name(TEXT)
		String getText();
	}

	/**
	 * A channel notifications are sent through.
	 */
	@Abstract
	interface Channel extends ConfigurationItem {

		/** Configuration name for the value of {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for the value of {@link #isActive()}. */
		String ACTIVE = "active";

		/**
		 * The name the channel is referred to by.
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * @see #getName()
		 */
		void setName(String value);

		/**
		 * Whether notifications are sent through the channel.
		 */
		@Name(ACTIVE)
		@BooleanDefault(true)
		boolean isActive();
	}

	/**
	 * A channel sending e-mails.
	 */
	interface MailChannel extends Channel {

		/** Configuration name for the value of {@link #getAddress()}. */
		String ADDRESS = "address";

		/**
		 * The address the e-mails are sent to.
		 */
		@Name(ADDRESS)
		String getAddress();

		/**
		 * @see #getAddress()
		 */
		void setAddress(String value);
	}

	/**
	 * A channel posting to a web hook.
	 */
	interface WebhookChannel extends Channel {

		/** Configuration name for the value of {@link #getUrl()}. */
		String URL = "url";

		/**
		 * The address the notifications are posted to.
		 */
		@Name(URL)
		String getUrl();

		/**
		 * @see #getUrl()
		 */
		void setUrl(String value);
	}

	/**
	 * A preset of a {@link Channel}, offered among the options of {@link DemoEditorConfig#getChannels()}.
	 */
	enum ChannelPreset {

		/**
		 * The mailing list of the team.
		 */
		TEAM_MAIL,

		/**
		 * The mailbox of the service desk.
		 */
		SERVICE_DESK,

		/**
		 * The web hook alerting whoever is on call.
		 */
		ON_CALL;

		/**
		 * A new channel prefilled as this preset says.
		 */
		public Channel createChannel() {
			switch (this) {
				case TEAM_MAIL:
					return mail("team", "team@example.com");
				case SERVICE_DESK:
					return mail("service-desk", "service-desk@example.com");
				case ON_CALL: {
					WebhookChannel result = TypedConfiguration.newConfigItem(WebhookChannel.class);
					result.setName("on-call");
					result.setUrl("https://hooks.example.com/on-call");
					return result;
				}
			}
			throw new UnreachableAssertion("No such preset: " + this);
		}

		private static Channel mail(String name, String address) {
			MailChannel result = TypedConfiguration.newConfigItem(MailChannel.class);
			result.setName(name);
			result.setAddress(address);
			return result;
		}
	}

	/**
	 * The options of {@link DemoEditorConfig#getChannels()}: every {@link ChannelPreset}, followed
	 * by the channel types for a custom channel.
	 */
	class ChannelOptions extends Function0<List<?>> {

		@Override
		public List<?> apply() {
			List<Object> result = new ArrayList<>(Arrays.asList(ChannelPreset.values()));
			result.add(MailChannel.class);
			result.add(WebhookChannel.class);
			return result;
		}
	}

	/**
	 * Creates the channel an option of {@link ChannelOptions} stands for: a prefilled channel for a
	 * {@link ChannelPreset}, an empty one for a channel type.
	 */
	class ChannelPresetMapping implements OptionMapping {

		@Override
		public Object toSelection(Object option) {
			if (option instanceof ChannelPreset preset) {
				return preset.createChannel();
			}
			if (option instanceof Class<?> type) {
				return TypedConfiguration.newConfigItem(type.asSubclass(Channel.class));
			}
			return null;
		}

		/**
		 * The type of the given channel, where it is among the options.
		 */
		@Override
		public Object asOption(Iterable<?> allOptions, Object selection) {
			if (selection instanceof Channel channel) {
				Class<?> type = channel.descriptor().getConfigurationInterface();
				for (Object option : allOptions) {
					if (option == type) {
						return option;
					}
				}
			}
			return null;
		}
	}

	/**
	 * Labels of the options of {@link DemoEditorConfig#getChannels()}: a {@link ChannelPreset} by its
	 * own label, a channel type as a custom channel of that type.
	 */
	class ChannelOptionLabels implements LabelProvider {

		@Override
		public String getLabel(Object object) {
			if (object instanceof Class<?> type) {
				return Resources.getInstance()
					.getString(I18NConstants.CUSTOM_CHANNEL__TYPE.fill(ClassLabelProvider.plainLabel(type)));
			}
			return MetaLabelProvider.INSTANCE.getLabel(object);
		}
	}

	/**
	 * When reminders are sent.
	 */
	interface Schedule {
		// Marker interface.
	}

	/**
	 * Configuration of a {@link Schedule}.
	 */
	interface ScheduleConfig<I extends Schedule> extends PolymorphicConfiguration<I> {
		// Common super type of the schedule configurations.
	}

	/**
	 * Sends reminders every day at a time of day.
	 */
	class DailySchedule implements Schedule {

		/**
		 * Configuration of a {@link DailySchedule}.
		 */
		public interface Config<I extends DailySchedule> extends ScheduleConfig<I> {

			/** Configuration name for the value of {@link #getTime()}. */
			String TIME = "time";

			/**
			 * The time of day, such as {@code "08:30"}.
			 */
			@Name(TIME)
			@StringDefault("08:00")
			String getTime();
		}

		/**
		 * Creates a {@link DailySchedule} from configuration.
		 */
		public DailySchedule(InstantiationContext context, Config<?> config) {
			// The demo only edits the configuration.
		}
	}

	/**
	 * Sends reminders once a week.
	 */
	class WeeklySchedule implements Schedule {

		/**
		 * Configuration of a {@link WeeklySchedule}.
		 */
		public interface Config<I extends WeeklySchedule> extends ScheduleConfig<I> {

			/** Configuration name for the value of {@link #getDay()}. */
			String DAY = "day";

			/** Configuration name for the value of {@link #getTime()}. */
			String TIME = "time";

			/**
			 * The day of the week.
			 */
			@Name(DAY)
			DayOfWeek getDay();

			/**
			 * The time of day, such as {@code "08:30"}.
			 */
			@Name(TIME)
			@StringDefault("08:00")
			String getTime();
		}

		/**
		 * Creates a {@link WeeklySchedule} from configuration.
		 */
		public WeeklySchedule(InstantiationContext context, Config<?> config) {
			// The demo only edits the configuration.
		}
	}
}
