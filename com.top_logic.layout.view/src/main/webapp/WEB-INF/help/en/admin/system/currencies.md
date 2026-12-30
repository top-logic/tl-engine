---
description: The tab Currencies - the currencies of the application and their conversion factors, creating, changing and deleting a currency.
order: 45
---

# Currencies

The tab *Currencies* lists the currencies in which amounts can be given, and what each of them is
worth. The application uses the conversion factors to convert an amount from one currency into
another, so a wrong factor makes every converted amount wrong.

## The conversion factor

All factors refer to one currency, the *system currency* of the application. It is the euro, unless
the configuration of the service *Currency system* in the tab [Services](doc:admin/system/services)
names another one. The *Conversion factor* of a currency says how many units of the system currency
one unit of it is worth:

| Currency | Conversion factor | Meaning |
|----------|-------------------|---------|
| EUR | 1 | The system currency itself. |
| USD | 0.92 | One dollar is worth 0.92 euros, so 100 dollars are 92 euros. |

Many sources give the rate the other way round, as the number of dollars for one euro. Enter the
reciprocal then: at 1.087 dollars for one euro, the factor is 1 / 1.087 = 0.92. Enter a
factor with the decimal separator of your number format, as 0.92 or as 0,92; the other separator is
refused.

Leave the factor of the system currency at 1, since all other factors are measured against it. The
application creates its currencies with the factor 1, so enter the actual value for each currency you
use.

## Changing a currency

Select a currency in the list to see it in the form next to it. *Edit* puts the cursor into the
factor.

| Field | Meaning |
|-------|---------|
| *Name* | The three-letter code of the currency, e.g. USD. The application finds a currency by this code, so each code exists only once. |
| *Conversion factor* | The value of the currency, see [above](#the-conversion-factor). It must be greater than zero, and is shown and entered with all its decimal places. |
| *Base currency* | The currency the factor refers to: the system currency. |
| *Format* | The number format in which amounts in this currency are displayed and entered, e.g. `#,##0.00`: the comma groups the thousands, the point stands for the decimal separator. Amounts are written with the separators of the number format of each user. |
| *Sort order* | A number an application can sort currencies by. This list and selection lists are sorted by the name. |

A new factor applies as soon as it is saved.

## Creating and deleting a currency

*New currency* opens a dialog with the same fields. *Delete* removes the selected currency after
asking. A currency that others name as their *Base currency* cannot be deleted; the message names
these currencies.

The system currency can neither be deleted nor renamed, because the service *Currency system* finds it
by its name. Its other values can be changed.

Which of these commands you are offered depends on your rights on currencies. Without the right to
change them you see the currencies, but no *Edit*.
