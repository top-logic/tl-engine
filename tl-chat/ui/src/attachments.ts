import type { AttachmentPolicy } from './features'
import type { bundle } from './i18n'

type Labels = ReturnType<typeof bundle>

function normalizeType(type: string): string {
  const bare = type.split(';')[0].trim().toLowerCase()
  return bare === 'image/jpg' ? 'image/jpeg' : bare
}

/** File pattern accepting every file. */
const ALL_FILES = '*.*'

/** MIME type accepting every file. */
const ALL_TYPES = '*/*'

/** Bare wildcard, the file pattern every name ends with. */
const ANY_NAME = '*'

/** The ending of a file name behind its last dot, in lower case; empty without one. */
function extension(name: string): string {
  const dot = name.lastIndexOf('.')
  return dot < 0 ? '' : name.substring(dot + 1).toLowerCase()
}

/**
 * Whether a file of this type is uploaded, or refused without asking the server.
 *
 * The server's `AcceptedTypesChecker` decides by the name of the file alone, with a table of the
 * MIME types of the extensions the browser does not have. The browser has the type the operating
 * system reports instead, which may be missing or name another application's type. It therefore
 * refuses a file only where the reported type and the name both speak against it:
 *
 * - The reported type is accepted, exactly or by its main type (`text/*`), or the name matches a file
 *   pattern (`*.zip`) by its ending or a plain name as a whole: allowed.
 * - MIME types are accepted, and no type is reported, or the extension is the subtype of an accepted
 *   one (`daten.csv` reported as `application/vnd.ms-excel`, with `text/csv` accepted): allowed here,
 *   and the server decides at the upload.
 * - Where only file patterns are accepted, the name decides alone, as on the server.
 */
export function typeAllowed(file: { name: string; type: string }, types: string[]): boolean {
  const accepted = types.map((type) => type.trim()).filter((type) => type.length > 0)
  if (accepted.length === 0 || [ALL_FILES, ALL_TYPES, ANY_NAME].some((all) => accepted.includes(all))) return true
  const mime = normalizeType(file.type)
  const main = `${mime.split('/')[0]}/*`
  const name = file.name.toLowerCase()
  const ending = extension(file.name)
  return accepted.some((type) => {
    if (type.includes('/')) {
      const acceptedMime = type.toLowerCase()
      return (
        mime === '' ||
        acceptedMime === mime ||
        acceptedMime === main ||
        (ending !== '' && acceptedMime.split('/')[1] === ending)
      )
    }
    const wildcard = type.lastIndexOf('*')
    if (wildcard < 0) return type.toLowerCase() === name
    return name.endsWith(type.substring(wildcard + 1).toLowerCase())
  })
}

/** A size in bytes as the reader of the given language takes it in, e.g. `10 MB`, or `1,5 KB` in German. */
export function sizeLabel(bytes: number, locale: string): string {
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let value = bytes
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit++
  }
  const shown = new Intl.NumberFormat(locale, { maximumFractionDigits: 1, useGrouping: false }).format(value)
  return `${shown} ${units[unit]}`
}

export interface AttachSelection {
  /** The files to upload. */
  usable: File[]
  /** Why the other files were left out, one sentence each. */
  problems: string[]
}

/** What a message carries already: the files attached and those on their way. */
export interface Attached {
  /** How many files. */
  count: number
  /** Their sizes together, in bytes. */
  size: number
}

/**
 * Picks out of dropped, pasted or picked files those the server would take, refusing the others.
 *
 * @param attached
 *        what the message carries already, so that the count and the size of the message cover both
 * @param policy
 *        which files a message of the conversation may carry; `null` while it is not known, and the
 *        server alone decides
 * @param labels
 *        the reader's language, for the refusal a rejected file gets
 */
export function selectAttachments(
  files: File[],
  attached: Attached,
  policy: AttachmentPolicy | null,
  labels: Labels,
): AttachSelection {
  if (policy === null) return { usable: [...files], problems: [] }
  const problems: string[] = []
  const usable: File[] = []
  let count = attached.count
  let size = attached.size

  for (const file of files) {
    if (policy.maxFiles <= 0) {
      problems.push(`${file.name}: ${labels.noAttachments}`)
      continue
    }
    if (!typeAllowed(file, policy.types)) {
      problems.push(`${file.name}: ${labels.typeNotAllowed(policy.typeNames.join(', '))}`)
      continue
    }
    if (policy.maxFileSize > 0 && file.size > policy.maxFileSize) {
      problems.push(`${file.name}: ${labels.largerThan(sizeLabel(policy.maxFileSize, labels.locale))}`)
      continue
    }
    if (count >= policy.maxFiles) {
      problems.push(`${file.name}: ${labels.atMostFiles(policy.maxFiles)}`)
      continue
    }
    if (policy.maxMessageSize > 0 && size + file.size > policy.maxMessageSize) {
      problems.push(`${file.name}: ${labels.messageLargerThan(sizeLabel(policy.maxMessageSize, labels.locale))}`)
      continue
    }
    count++
    size += file.size
    usable.push(file)
  }
  return { usable, problems }
}

/** Whether a drag carries files, as opposed to text dragged inside the page. */
export function dragHasFiles(transfer: DataTransfer | null): boolean {
  if (!transfer) return false
  return Array.from(transfer.types ?? []).includes('Files')
}
