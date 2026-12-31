---
description: Read before writing any .view.xml (and view-layer/mobile before composing the first page - a list with its detail is an <adaptive-detail>) - when composing existing controls instead of writing React components, choosing panel insets (spacing model, with-inset), making content fill the available height (the fill contract), or styling one element with css-class.
order: 10
---

# Basics: composition, spacing, height and styling

Before composing the first page of an application, read [pages for a phone and a wide screen](doc:view-layer/mobile): which element a page of a selection and its detail, of panes that belong together, or of a three-level drill-in is built from.

## The `.view.xml` layer is a composition layer, not a place for new React components

`com.top_logic.layout.view` is declarative: a `.view.xml` assembles existing React controls (`TLPanel`, `TLWindow`, `TLForm` / `TLFormField`, `TLTextInput`, `TLButton`, `TLText`, `TLDialog`, …) through `UIElement` configs (each a `@TagName`) and view commands / actions. To build a feature (a login dialog, a user menu, …), compose these via XML plus small Java `ViewCommand` / `ViewAction` / `ViewExecutabilityRule` / `UIElement` classes that reuse existing controls. Do **not** hand-roll bespoke monolithic React components. A new React control is justified only for a genuinely new generic widget (e.g. a `type=password` input), not for assembling forms / buttons that already exist.

- **Forms** bind to a model object: `<form input="ch"><field attribute="x"/>`. A value that belongs to no object is entered with a `<value-input>` (next bullet), not by wrapping it in a transient model type; a field's control is chosen by a `<input-control><impl class="…Provider"/></input-control>` annotation on the attribute, or — where the choice belongs to one place in the user interface rather than to the model — by `<field attribute="x"><input-control class="…Provider" …/></field>` in the view itself (`FieldElement.Config.getInputControl()`), whose `class=` names the same `ReactFieldControlProvider` and carries its configuration.
- **View-owned values: `<value-input value="ch" type="…"/>`** (`ValueInputElement`). A value that belongs to the view rather than to an object - the term a table filters by, the status a list is narrowed to - needs no form and no object: the element binds the channel to an input control in both directions (what the user enters becomes the channel value, a value the channel receives from elsewhere appears in the input).
  - `type` is a `TLModelPartRef` and decides the input; it defaults to `tl.core:String`. The control is resolved by `FieldControlService.createFieldControl(context, type, annotations, spec, model, control)` over the type and the element's own `<annotations>` (below) - the same chain that picks the control for a `<field>` over an attribute of that type, with the input in the place of the attribute. So `tl.core:Integer` is a number input, `tl.core:Date` a date picker, `tl.core:Boolean` a checkbox, `tl.core:Text` a text area, and an enumeration or a class a dropdown.
  - **The value is declared like an attribute of a class in the model**, with the vocabulary of a `<property>` / `<reference>` in the model XML: `type`, `mandatory`, `multiple`, `ordered` and `<annotations>` (`ValueInputElement.Config` extends `AttributeConfigBase`).
    - `mandatory="true"` says the value may not be empty, as the flag of an attribute does: the field model is marked mandatory, so the chrome shows the required marker, a radio group offers no button for no value, a dropdown no clear button, and segments or chips cannot be un-selected. An input the user types in (a text, a number, a date) that is emptied reports the missing value at the field with the message of the mandatory check of a form (`MandatoryConstraintCheck`) until a value is entered again; the empty value still reaches the channel, but the `<on-submit>` command does not run on it. A value the input receives from its channel is not reported until the user enters or submits a value: a command that empties the channel for the next input, or a change of selection that does, leaves the input without an error.
    - `<value-count max="3"/>` among the `<annotations>` of a `multiple="true"` input limits the number of its values as it does for an attribute: more values make the field invalid with the message of the value count check (`ValueCountConstraintCheck`), the `<on-submit>` command does not run on them, and the control adding values offers no further one at the maximum (see [the maximum number of values](doc:view-layer/forms#the-maximum-number-of-values)).
    - `<annotations>` act on the input as they act on a field of an attribute: they are the annotation lookup the control is chosen and configured by, and an annotation the input does not state is taken from the type. `<classification-display value="radio"/>` turns the dropdown of an enumeration into a radio group, `<multi-line/>` a text into a text area, `<format>` sets the format of a number or a date.
    ```xml
    <value-input mandatory="true" type="my.module:Status" value="state">
      <label>
        <en>Status</en>
      </label>
      <annotations>
        <classification-display value="radio"/>
      </annotations>
    </value-input>
    ```
  - A value of an enumeration or a class is chosen from options: without an `options` expression these are the classifiers respectively the instances of the type (`AttributeOptions.optionsFor(type)`). `options` is a TL-Script expression that sees the values of the `<inputs><input channel="…"/></inputs>` channels as variables named after the channels, or by their `as` names - like the scripts of `<execute-script>`. While the input is displayed, its options follow the model: they are recomputed whenever one of those channels changes, an object of one of the `observed-types` (comma-separated type names) is created, or an offered option is changed or deleted - the `RowSourceObserver` a `<table>` and an `<object-list>` follow their elements with, begun when the input control is attached and stopped when it is detached. Without `observed-types`, the type of the value is observed if it is a class, so `<value-input type="my.module:Customer"/>` offers a customer created after the view was built, also where an `options` expression selects among the instances of that type; an expression computing its options from objects of other types names those types in `observed-types`. The options of an expression are offered in the order it computes them; those of the type in the order the type gives them (classifiers as declared, instances by label). `option-order` (`OptionOrder`) states the order instead: `by-label` sorts the options by their labels - the simple way to sort the result of an expression, which would otherwise have to sort it itself -, `as-given` keeps the order of their source; an `order` stated at the `input-control` wins over it. Every `inputs` property of the view layer - here, a `<table>`'s `<rows>`, a column declaration, an action - reads both notations: the nested `<inputs><input channel="…"/></inputs>` and the comma-separated attribute `inputs="a, b"` (`Inputs`). `multiple="true"` makes the channel carry a collection instead of a single value; a single-valued selection is unwrapped, so the channel holds the value itself and not a list of one. `ordered="true"` (only together with `multiple`, otherwise a configuration error) lets the user arrange the chosen values as in the field of an ordered attribute - by dragging their chips or with Alt+arrow - and the channel holds them as a list in the order shown (`FieldSpec.setOrdered`).
  - Further properties: `label` (a `ResKey`; without it the input stands alone, without the label chrome), `label-position` and `readonly`.
  - **A computed label: `label-expr`** is a script over the `inputs`, for an input whose meaning depends on what is displayed. It yields a text, an internationalized text (`#('Text'@en, 'Text'@de)`) or any other value shown by its label; where it yields nothing, the fixed `label` is shown. While the input is displayed, the label follows the input channels, the objects they hold and the `observed-types`: ``<value-input inputs="parameterValue" label-expr="$parameterValue.get(`demo.parameters:ParameterValue#column`)" label-position="hide-label" observed-types="demo.parameters:ParameterColumn" value="text"/>`` names an input by the column its value belongs to.
  - **Inside a `<form>`, a `<value-input>` follows the form's edit mode**: its value can be changed only while the form is edited, and the required marker of a mandatory input is shown only then, as for a `<field>`. `edit-mode="ch"` names a channel whose boolean value decides instead (`true` = changeable), and the form's mode is then ignored - for an input whose value belongs to the view, not to the edited object, e.g. a filter shown in a form in view mode, which names a channel `<channel name="always" init="true"/>`. Outside a form and without `edit-mode`, the input is always changeable. `readonly="true"` wins over both.
  - **An input standing without a visible label** - in an app bar, in a toolbar, above a list - says what it is for in two places. `placeholder` (a `ResKey`) is the text shown inside the input while it is empty: "Search" in a search box, `name@example.com` in a mail address; it disappears with the value entered. It is a property of the field description (`FieldSpec.setPlaceholder(…)`) rather than of one control, so every control `FieldControlService` builds from such a description carries it - the text and number inputs render it, a control that has nothing to show an empty box in ignores it. `label-position="hide-label"` then takes the label out of the display but keeps it as the *name* of the input: `TLFormField` keeps the label text in a visually hidden `label` (`tl-visually-hidden`) that refers to the input by `for` and names it through `aria-labelledby`, so the input keeps its accessible name without a visible label. An input that keeps its `label` and hides it is named for a screen reader; one that drops the `label` altogether is not. A group of radio buttons or checkboxes (`TLChoiceGroup`) names each option by a `label` of its own wrapping the input and its text, which makes the text part of the hit area; the field's label, which may not contain those labels, names the group as a whole through `aria-labelledby`.
  - **The label inside the input.** `label-position="placeholder"` - on a `<value-input>` as on a `<field>` - is the shortest way to show a label in the empty input instead of beside it: the label is hidden as with `hide-label` and stays the accessible name, and the input shows it as its placeholder. An explicit `placeholder` and the value an attribute inherits from its fallback take precedence; the label returns as soon as neither is there. An input without a place for a text - a checkbox, a slider, a group of radio buttons, a table - shows no label, as with `hide-label`. On a model attribute, the annotation `<label-position value="placeholder"/>` does the same for every form showing it.
  - **A search field out of the box.** An input that narrows what a view shows is three properties on top of the submit hook, so an application needs no element of its own: `icon` draws a `ThemeImage` inside the input ahead of what is typed, `clearable="true"` adds the button that empties it (shown only while the input holds something, writing the empty value at once), and `debounce` says how long the input waits after the last keystroke before the typed value reaches the channel, written as a duration (`@Format(MillisFormat.class)`). All three ride on the field description (`FieldSpec.setIcon(…)` / `setClearable(…)` / `setDebounce(…)`) and are applied by `ReactFieldControlProvider.createField(…)`, like the `placeholder`. `TLTextInput` renders icon and clear button - a search field is a text -, `TLNumberInput` and `TLPasswordInput` the clear button; the icon and the button sit in the same `tl-field-group` as the link that opens a `url` / `email` / `tel` value, in the order `[icon] input [clear] [link]`, and a text area shows the clear button at the end of its first line. `clearable` is for an input the user empties by deleting what is typed: a text in a single line or in a text area, a password, a number. An input over a date, a time of day or a selection offers the clear button on its own whenever it is not mandatory, since its value cannot be deleted character by character.
    ```xml
    <view>
      <channels>
        <channel name="q"/>
      </channels>
      <query-bindings>
        <bind
          channel="q"
          query-param="q"
        />
      </query-bindings>
      <value-input
        clearable="true"
        debounce="300ms"
        icon="css:fa-solid fa-magnifying-glass"
        label-position="hide-label"
        type="tl.core:String"
        value="q"
      >
        <label>
          <en>Search</en>
        </label>
        <placeholder>
          <en>Search tickets</en>
        </placeholder>
      </value-input>
    </view>
    ```
    The delay is the span a *typed* value is held back; a value that is picked - a dropdown, a date picker, a checkbox - reaches the channel with the choice and waits for nothing. An input whose value the server rewrites as it stores it (a number, a date, a web address, a text with a value normalizer) holds the value back until the input is left or Enter is pressed (`setSendValueOnBlur(true)`), so that the rewritten text never replaces what is being typed. A number - also a duration or a number with a unit - follows the typing where the input states a `debounce`: after each pause the number typed so far reaches the channel (command `valueTyped`), while the text stays as typed and is formatted only when the input is left. A text that is no number yet, such as `-`, leaves the channel as it is and shows no error while typing; an emptied input means no value. What is computed from a number can thus follow the typing, e.g. the rest of an amount distributed over several lines (`<value-input type="tl.core:Double" value="amount" debounce="300ms"/>`). A command run by `<on-submit>` waits for the finished edit all the same. The other held back inputs ignore the delay. A `<field>` of a form takes the same property (`DebounceOptions`): `<field attribute="unitPrice" debounce="300ms"/>` writes the number typed so far to the edited object after each pause, so that computed fields, constraints and the executability of commands follow, as they do for a text; nothing is stored before the form is saved. Without a stated delay a text input uses the one span every typed input shares, `VALUE_DEBOUNCE_MS` (300 ms) exported from the bridge. The three are rendering-only: `ReactFormFieldControl.scriptingPresentationKeys()` keeps `icon`, `clearable`, `debounceMs` and `sendWhileTyping` out of the headless projection, while the `placeholder` stays in it, being the text a label-less input names itself by. The three hand-rolled search boxes elsewhere in the layer - the table filter bar, the dropdown search, the icon-select popup - are controls of their own and are unaffected.
  - **Layout: `<fields>`** (`FieldsElement`). A `<value-input>` renders the label-and-input chrome of a field but, standing outside a `<form>`, gets none of the grid a form renders around its fields. `<fields>` is that grid on its own (`ReactFormLayoutControl`, `TLFormLayout`): the auto-fit columns (`max-columns`, 3 by default), and the `FormLayoutContext` a `TLFormField` reads to move a label from beside its input to above it when the column is narrower than 400px (`label-position` `auto` by default, or fixed `side` / `top`; the field-level `after` / `hidden` are rejected). A `<fields>` also stands inside a `<form>`: it lays out the fields of one area of a form whose areas are panels or split panes, and then follows the form's edit mode (the grid is read-only while the form is not being edited, so its fields show the read-only chrome; `FormLayoutEditModeBinding`). A plain `<form>` needs no `<fields>`, being such a grid already; a `<field>` still needs a `<form>`, since `<fields>` carries no object. The grid of a `<form>` or `<fields>` is a plain layout that reaches up to its container border; where it stands and how it keeps its distance is described in "Spacing model" below.
  - **The same grid options on `<form>`** (`FormLayoutOptions`, shared by `FormElement.Config` and `FieldsElement.Config`). A `<form max-columns="1" label-position="side">` states the greatest number of columns its fields are laid out in and where their labels stand, exactly as `<fields>` does — `max-columns` is a ceiling, not a count, so a narrow display still shows fewer columns and a phone a single one. Up to `max-columns="3"`, a column is added only where every column stays at least 400px wide, so that labels of the position `auto` stand beside their inputs in all but the narrowest forms; a form of four or more columns is a dense one, whose columns may be as narrow as 16rem and then have their labels above the inputs. This is what a detail pane narrower than the three columns of the default asks for: left to itself it fills the width it has with two columns, while `max-columns="1"` plus `label-position="side"` keeps one column with the labels beside the inputs at every width. A `<field>` stating a `label-position` of its own keeps it.
    ```xml
    <form input="selectedMilestone" label-position="side" max-columns="1">
      <field attribute="name"/>
      <field attribute="dueDate"/>
    </form>
    ```
  - **Sections: `<group>`** (`GroupElement` → `ReactFormGroupControl`, `TLFormGroup`). A group gathers the fields that belong together under a heading of its own — Text, Numbers, References — and takes part in the grid of the enclosing `<form>` or `<fields>` instead of opening a grid of its own, so the fields inside a section line up with the fields outside it, column for column. `<label><en>…</en><de>…</de></label>` is the heading; a group without one is set apart by its frame alone. `border` draws that frame (`none` by default, `subtle` a thin line in the subtle border color, `outlined` one in the strong border color), `collapsible="true"` lets the user fold the section away from its heading and `collapsed="true"` starts it folded. `full-line` (`true` by default) spans the section over the whole width of the grid and distributes its fields over the columns; `full-line="false"` confines it to a single column, where its content stacks one item below the other. A group holds any view content — fields, texts, further groups — so sections nest.
    ```xml
    <group border="subtle" collapsible="true" collapsed="true">
      <label>
        <en>Source code</en>
        <de>Quelltext</de>
      </label>
      <field attribute="xmlSource"/>
      <field attribute="jsonSource"/>
    </group>
    ```
    The demo is the "Edit demo object" dialog of `com.top_logic.demo.react`'s Attributes page (`WEB-INF/views/attributes-detail.view.xml`), whose fifty fields stand in eight sections.
  - **Submit hook**: `<on-submit>` names a `ViewCommand` run over the value the user finishes entering - one input plus one command over what was entered, which is what a search field or a jump-to box is. The value reaches the channel first, then the command as its main argument named `value` (`submit-as="term"` on the `<value-input>` names it otherwise), so the command's `<execute-script function="… $value …">` uses it directly and needs no `inputs` channel of its own (see [named arguments](doc:view-layer/commands#a-command-is-a-chain-of-actions-over-named-arguments)). The property defaults to `GenericViewCommand` (`@ImplementationClassDefault`), so the actions stand inside the element:
    ```xml
    <fields>
      <value-input value="jump">
        <on-submit>
          <execute-script function="all(`demo.tickets:Ticket`).filter(t -> $t.get(`demo.tickets:Ticket#name`) == $value).firstElement()">
            <with-result>
              <write-channel name="ticket"/>
            </with-result>
          </execute-script>
        </on-submit>
      </value-input>
    </fields>
    ```
    Another command is `<on-submit class="fq.MyCommand" .../>`.

    **When the command runs** is decided by `submit-on` (`ValueInputElement.Config.getSubmitOn()`, enum `SubmitOn`) for a field the user *types* in - a text, a number:
    - `enter` (default): the command runs when the user presses **Enter** - search fields, jump-to boxes, any input whose value is a request.
    - `change`: the command runs on **each edit the user finishes** - by Enter, or by leaving the field after changing its value - once per edit. For an input whose value is applied at once:
      ```xml
      <value-input type="tl.core:Integer" value="pageSize" submit-on="change">
        <on-submit>
          <write-channel name="appliedPageSize"/>
        </on-submit>
      </value-input>
      ```

    **The entered value reaches the channel and the server in every case** - when the field is left as well as on Enter - whatever `submit-on` says; `submit-on` only decides whether the command runs at that point. A field that is *picked* from - a dropdown, a date picker, a checkbox, a radio group - has no typing to finish, so **every choice runs the command** and `submit-on` has no effect there; the element follows `ChannelFieldBinding.setCommitListener(…)`, which reports only values the user produced (a value pushed in from the channel is not a commit). A multi-line text area runs its command only with `submit-on="change"`, on leaving it: Enter is part of the text.

    On the server, `followSubmit(…)` asks the control: a control with `ReactFormFieldControl.commitsEdits() == true` (`ReactTextInputControl` single- and multi-line, `ReactNumberInputControl`, `ReactPasswordInputControl`, `ReactI18NStringInputControl`) gets `setCommitListener(…)` for `change`, and `setSubmitListener(…)` for `enter` where it `hasSubmitGesture()` (single-line text, number, password). On the client, every typed input runs the shared `useTLTypingField()` bridge hook: the `commitEdits` state, set by `setCommitListener(…)`, makes it send the `commit` command once per finished edit after the value; the `submitOnEnter` state, set by `setSubmitListener(…)`, makes plain Enter send the `submit` command (`FieldSubmitArguments`, carrying the text, so one recorded step both stores and submits it). A failure the listener throws - the command's refusal included - is the failure of the client's command, so it is shown to the user.
  - **`input-control`** names the control the value is entered in, overriding the one the type leads to - the same property `<field>` carries, resolved by the same chain: `<value-input type="demo:Priority" value="p"><input-control class="com.top_logic.layout.view.form.SelectControlProvider" display="segmented"/></value-input>`. It reaches `FieldControlService.createFieldControl(context, type, annotations, spec, model, control)`, whose first step builds the named provider and skips the type-based resolution entirely. The same choice can be stated as an annotation, `<annotations><input-control><impl class="com.top_logic.layout.view.form.SelectControlProvider" display="segmented"/></input-control></annotations>`, exactly as on an attribute of the model; it is consulted where the element names no `input-control` of its own, so the property wins over the annotation. See "Display variants of input fields" below.
  - The tag is `value-input`, not `input`: `input` is the name of the channel property ~21 element configs declare, and a content tag that shadows a property name of the same config makes that config invalid outright - "Ambiguous content tag name 'input': May either represent the property getInput(), or a content element of the default container" - which would take out `<form>`, `<anchor>`, `<switch>` and every other element that has both an `input` channel and children.
- **Dialogs** open a `.view.xml` via `<open-dialog dialog-view="…">`; close via `CancelDialogCommand` / `DialogManager.closeTopDialog`. `CancelDialogCommand` and `<close-dialog/>` drop unsaved input without asking, as a button *Cancel* promises. A button *Close* of a dialog with editable content sets `check-dirty="SELF"` on its command: the user is then asked to save or discard the input, as the ✕ and Escape do. `currentUser()` is a TL-Script function usable in `<derived-channel expr="…">`.
- **Referencing a `UIElement` impl by `class=` in view content.** View content lists resolve entries by `@TagName`, so an app-specific element that should not claim a global tag is placed via the content property's *entry tag* plus `class=`. The `children` content property (`ContainerElement.Config`) is `@EntryTag("child")`, so write `<child class="fq.MyElement"/>` inside a `<panel>` / container. If a cell provider is reusable, make it public rather than justifying a separate element; justify a separate element by genuinely different data / behavior.
- **Standalone form-field controls bind to a `FieldModel`.** For a standalone field control (e.g. a checkbox cell), use the concrete `com.top_logic.layout.form.model.AbstractFieldModel` + `FieldModelListener` — not `FormContext` / `FormField` / `FormFieldAdapter`, which belong to the classic UI. `AbstractFieldModel` is editable by default and needs no `FormContext` parent.
- Modifying persistent state from a control's value listener needs a transaction; the listener has no ambient one, so open `beginTransaction()` there (or buffer changes and apply them under one transaction on save).

### The Enter of an input method composition

A person who types with an input method (for example for Japanese) ends a composition with Enter. This Enter belongs to the input method, in every input of the view layer: it submits nothing, picks no entry of a list and runs no command bound to the key (`key="ENTER"`). The next Enter does.

A key belongs to a composition when `isComposing` is set or when its key code is 229. Safari needs the key code: it ends the composition before it reports the Enter. A control of an application that handles a key in an input calls `isCompositionKey(event)` of `tl-react-bridge` first and leaves such a key alone. A React handler passes `event.nativeEvent`.

## Spacing model

Containers are flush: a `<panel>`, a `<tab>`, a `<pane>`, a dialog window and the simple layouts `<stack>` / `<grid>` lay their content out up to their border and add no padding. The content owns its breathing room:

- **Content that fills** - a `<table>`, a `<tree>`, a `<data-list>`, a `<flow-diagram>`, a `<split-panel>`, a `<tab-bar>` of its own panels, an `<adaptive-detail>`, an `<html display="document">` - stays edge to edge. Nothing is set.
- **Content that flows** - texts, stacks, grids, alerts, buttons, cards, a form that does not span its container - keeps the page inset as distance to the border (`tl-inset`; how far is decided by the surface it stands on: 1.5rem on a page, 1rem in a panel, drawn as a card or not). Where it stands decides how:
  - directly in a `<panel>`: `with-inset="true"` on the panel (first choice). It insets the panel body, not the title and the toolbar (`PanelElement.Config` extends `InsetOptions`).
  - a `<form>` or `<fields>` that is the content of a dialog, a tab or a pane, or the sole content of a panel: `with-inset="true"` on the form / fields (`FormLayoutOptions` extends `InsetOptions`).
  - any other content not directly in a panel (a tab, a pane, a wizard step, a `<visible-if>` that must not leave an empty padded box behind): wrap it in `<inset>` (`InsetElement`).

All three render the same `ReactInsetControl` (`.tl-inset`). Content is inset **once**: a panel with `with-inset` holds no form / fields with `with-inset` and no `<inset>`. A nested `<panel>` is a container of its own and decides for its own body. Where the content is to stand closer to the title above it and the border below it - the entries of a list drawn as cards - `inset-size="compact"` beside `with-inset`, or on the `<inset>`, reduces the space above and below (`InsetSizeOptions`); at the sides the content still lines up with the title.

```xml
<panel with-inset="true">
  <title>
    <en>Alerts</en>
  </title>
  <text>
    <label>
      <en>A highlighted message in the content of a view.</en>
    </label>
  </text>
  <alert severity="info">…</alert>
  <form input="obj">
    <field attribute="name"/>
  </form>
</panel>
```

A body mixing both - an explanation above a table - is a judgment call: leave the panel flush to keep the table edge to edge and wrap the text in `<inset>`, or nest the table in a panel of its own.

Checklist: content glued to the border of its container → `with-inset="true"` on the panel, or on the form / fields, or an `<inset>` around it.

## Filling the available height: the fill contract

A control that should span the height its container offers - instead of growing with its content - carries the CSS class `tl-fill`, which the design system package (`layout.css`) turns into `flex: 1; min-height: 0`. That bounds the control only while its container has a definite height itself, so the decision is not local: a container hosting a filling child has to fill in turn, up to the first box that is bounded anyway (the viewport-high mount point, a tab-content region, a split pane). This chain is a property of the path through the control tree, which is why it lives in the React bridge (`react-src/bridge/fill.ts`) rather than in a CSS selector enumerating the child types allowed to grow.

A container component therefore declares how it takes part:

- `useFill(fills, ownHeight?)` — a fixed decision by the control's own configuration: a table, a tree and a `<data-list>` always report filling. `ownHeight` marks a control with a natural height of its own (a table or a list as high as its rows, a tree as high as its nodes, a split panel as high as its stacked panes), which takes that height in a flow region (below) instead of filling. Returns the class for the root element.
- `useFillHost(alwaysFills?)` — a container: it fills while it always does (a split panel, whose panes are sized proportionally; a tab bar, whose strip stays pinned) or while one of its children reports filling, and reports that on to its own container. Returns the class plus the host to provide to the children (`<FillProvider host={…}>`).
- `<FillBarrier>` — ends the chain: a region bounded on its own that scrolls what does not fit (a tab content area, a pane of a `<split-panel>`, the body of a `<panel fill="false">`), or a surface laid out apart from the page (a dialog, a window, a drawer). A filling control inside resolves its height against that region, and nothing outside reacts to it. It ends a flow region as well.
- `<FlowRegion flowing height?>` with `useFlowRegion()` / `useFlowHeight()` — marks content as standing in a flow region: a part of one column that scrolls as a whole, the panes of a split panel stacked on a phone or because it has too little room for them. There a control with a height of its own takes it (`useFill(true, true)` reports no filling), so a table shows all its rows and a nested split panel stacks its panes as well; a control without one that fills (a PDF viewer, a document frame) makes its containers fill up to the stacked pane, which is then exactly as high as the visible area of the scrolling column (`useFlowHeight()`, given by the column as `height`). The flow region reaches through every container down to the next `<FillBarrier>`; a region that stands in the flow itself (the body of a `<panel>` that is not maximized) passes it on inside its barrier.

**A bounded region gives its content the region's height.** The regions bounded on their own that host a single content - a split pane, the content of a tab, the content area of the app shell, of a sidebar and of an adaptive detail, the body of a window and of a drawer - carry the design system class `tl-region`, a one-cell grid (`grid-template-rows: minmax(0, 1fr)`, `grid-template-columns: minmax(0, 1fr)`) that stretches its content to the region's height whether it fills or not. A filling content (a table, a panel around a table) is thereby held to exactly that height and scrolls inside itself; a content of its own size (a panel with a form) spans the region as well. Where such a content is taller than the region, a panel scrolls its body and keeps its title bar and button bar in view; other content overflows its box and the region scrolls. The content area of an adaptive detail is the one region that does not end the fill chain: a filling content in it reports to the container of the `<adaptive-detail>`.

**A `<panel>` follows its content.** It is a fill host for its body: a panel around a table, a split or another filling panel fills, so the same panel with a table spans the height in a tab, a split pane, a frame of a tile stack and a stack alike, and the table scrolls its rows itself. Around content of its own size a panel is as high as that content in a stack, and as high as the region in a bounded region (see above). `fill="true"` makes the panel fill around content of its own size as well. `fill="false"` ends the chain at the panel body: where nothing else gives the panel a height - several panels listed one below the other in a scrolling panel body - it stays as high as its content and a table inside shows all of its rows.

**Filling content keeps a usable height.** A filling control without a filling child - a PDF viewer, a document frame, a diagram, an editor - never shrinks below `--tl-size-11` (10rem, `layout.css` of the design system) or the height of its container, whichever is less; a table keeps its head, three rows and its foot, which fit wholly at that minimum. Where its container has less room - form rows above a document in the landscape view of a phone - the next scrolling region (the body of the panel, a bounded region) scrolls, and once the rows above are scrolled away the content stands wholly in view. The containers between keep giving way, so a panel keeps its title bar and button bar in view.

**A `<chart>` fills and keeps a minimum height.** It takes the height its container offers - a panel, a dashboard tile, what a `<stack>` has left - but never less than its minimum height (`--tl-size-12`). In a container without a height of its own (a `<panel fill="false">`) it has exactly that height. A `<stack>` or `<inset>` around it does not shrink below the chart and its other content, so on a page taller than its region the next element follows below the chart and the region scrolls. A stack that also holds another filling control (a table, a panel) shrinks to its region as usual, and that control scrolls inside.

**An `<anchor>` and a `<context-menu>` follow their content.** Both are fill hosts: a table, a filling panel or a chart in them is as high as it is without the wrapper, also in a stacked split pane. Content of its own size keeps its height; the anchor, the target of a scroll link, is then as high as that content.

A container that declares nothing is opaque: a filling control inside it does not grow it, so a new container element that lays out vertical space adds its declaration.

**A `<form>` takes part as a fill-following container.** A `<split-panel>` or a `<panel fill="true">` inside a form fills the frame the form sits in, and the form asks its own container for that height in turn; around content of its own size the form is exactly as high as that content. A page-spanning `<form>` around a split panel is therefore the way to get a single Edit/Save/Cancel set for a whole page over one object: the panes are sized proportionally by the frame, not by the fields they hold. While it hosts a filling region the form lays itself out as a column (`.tl-form-layout--fill`). A frameless editable table (`<table row-edit="…">` or `<tree-table row-edit="…">`, `RowSetTableControl`) is such a filling region: it fills the height the form is offered, so the table scrolls internally. In a flow region it is as high as its rows, like any table. A form without an object shows its message in the middle of the height it is offered; in a flow region it is as high as the message.

The areas inside such a page-spanning form therefore put their fields in `<fields>` grids: neither the form nor a panel pads its content, so the grid lays out the fields of an area responsively, following the form's edit mode, and sets `with-inset="true"` to keep them off the panel border.

```xml
<form input="selected">
  <split-panel orientation="horizontal"><panes>
    <pane size="50" unit="%"><panel><title>…</title>
      <fields>
        <field attribute="name"/>
        <field attribute="description"/>
      </fields>
    </panel></pane>
    …
  </panes></split-panel>
</form>
```

A `<dashboard>` bounds its tiles instead of following them. Its grid has a definite row unit - `row-height`, a CSS length defaulting to `16rem` - and a tile is as many of those units tall as its `row-span`, plus the gaps between them. Each tile is a barrier: a panel that fills or a table inside it resolves its height against the tile and scrolls there, and the request reaches neither the dashboard nor whatever hosts it. Content that does not fill and is taller than its tile scrolls inside the tile as well.

## Styling a single element: `css-class`

Every element of a view takes a `css-class`, because the property is declared once on
`UIElement.Config` and thereby inherited by every element configuration — a `<stack>`, a `<panel>`,
a `<table>`, a `<button>`, an element an application brings itself. The class is written on the root
element of the control displaying that element, beside the classes the control's kind brings itself:

```xml
<stack css-class="tlDemoHero">
	<text
		css-class="tlDemoHeroTitle"
		label="Welcome"
	/>
</stack>
```

```html
<div class="tl-stack tl-stack--column tl-stack--gap-default tlDemoHero">
  <span class="tl-text tl-type-body tlDemoHeroTitle">Welcome</span>
</div>
```

Several classes are written separated by spaces, as in HTML.

The stylesheet the classes are defined in belongs to the application and is announced through the
`ClientResources` service, next to the application's own bundles:

```xml
<config service-class="com.top_logic.layout.react.resource.ClientResources">
  <instance class="com.top_logic.layout.react.resource.ClientResources">
    <resources>
      <stylesheet name="tl-demo-react-css"
        resource="/style/tl-demo-react.css"
      />
    </resources>
  </instance>
</config>
```

The application's stylesheet names no `layer`, so its rules are unlayered: they win against the
engine's stylesheets (layer `tl`) and against the rules of a component library rendering the
element, e.g. Material UI (layer `mui`), whatever the specificity and the position in the page. A
rule `.tlDemoGlass { background: … }` therefore beats the background of the MUI `Card` the element
is rendered with. See [Cascade layers](doc:view-layer/theme-tokens#cascade-layers).

A modifier class of a kind — `tl-text--truncate`, `tl-inset--compact` — is not the way to reach one
element. Those classes are what a control writes for the display options of its own kind, so writing
one in `css-class` styles that element by a rule the engine owns and may change; and it reaches the
one element only by accident, since the engine writes the same class on every element that carries
that option. A display option that is part of the element is a configuration property of its own —
`<text overflow="ellipsis">` is such a property, not a class — and everything else is an application
class of the application's own naming.

On the server, the class travels as one state key of `ReactControl` (`setCssClass(String)`); on the
client, the component composes its root `className` from it with `rootClassName(state, …)`. Both are
described in [A new `UIElement`](doc:view-layer/new-ui-element), which an element of an application follows.
