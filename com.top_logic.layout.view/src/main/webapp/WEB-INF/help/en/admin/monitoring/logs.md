---
description: The tab Logs - the log files of the application, downloading them, and searching their entries.
order: 80
---

# Logs

The tab *Logs* reads the log files of the application for you, so nobody needs a shell on the server
to find out why something went wrong. It has two parts: the *Log files* on the left and their
*Entries* beside them.

## Log files

The table lists the files in the log folder of the application with their *File* name, *Size* and
*Last modified* time. The column *Download* saves a file to your computer, e.g. to attach it to a
support request.

Select a file to see only its entries; without a selection, the entries of all log files are shown.
On a narrow screen the entries replace the list of files; the breadcrumb *Log files* leads back.

## Entries

Each entry of the log is one row:

| Column | Meaning |
|--------|---------|
| *Time* | When the entry was written. |
| *Severity* | How serious it is, e.g. an error, a warning or just information. Filter it to see only the errors. |
| *Log file* | The file the entry comes from. |
| *Category* | The part of the application that wrote it. |
| *Thread* | The thread that wrote it. |
| *Message* | What happened. |
| *Details* | Further lines, usually a stack trace. The cell shows the first line; its button opens all of them in a dialog, from which they can be copied. |

The most serious entries come first, and among them the newest, until you sort the table yourself.
A further column *Log kind* can be added through the column selection of the table.

The toolbar of the entries offers:

- *Refresh* reads the files again, so that entries written since show up. The selected file stays
  selected.
- *Print to console* writes the message and the details of the selected entry to the console of
  the server - handy when someone watches the console or a tool collects it.
- *Export to Excel* saves the displayed entries as an Excel file.

## Good to know

- Of a single large file only the last part (the last 4 MB) is read; the oldest entries of a big
  file may therefore be missing.
- The list of files is read when the tab is shown; a file created since appears only when the tab
  is shown anew.
- Too much or too little in the logs? How chatty the application is, is set in the tab
  [Log levels](doc:admin/system/log-levels) of the section *System*.
