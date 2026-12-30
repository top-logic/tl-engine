import { describe, expect, it } from 'vitest'
import { selectAttachments, sizeLabel, typeAllowed } from './attachments'
import { bundle } from './i18n'

/**
 * The browser refuses a file before it is uploaded, by the attachment policy of the conversation: for
 * its type only where both the reported type and the name speak against it, since the server's
 * `AcceptedTypesChecker` decides by the name.
 */

function file(name: string, type: string, size = 4): File {
  return new File([new Uint8Array(size)], name, { type })
}

describe('typeAllowed', () => {
  it('matches a MIME type exactly and by its main type', () => {
    expect(typeAllowed(file('a.csv', 'text/csv'), ['text/csv'])).toBe(true)
    expect(typeAllowed(file('a.txt', 'text/plain'), ['text/*'])).toBe(true)
    expect(typeAllowed(file('a.png', 'image/png'), ['text/*'])).toBe(false)
    expect(typeAllowed(file('a.jpg', 'image/jpg'), ['image/jpeg'])).toBe(true)
  })

  it('matches a file pattern by the ending of the name, ignoring case', () => {
    expect(typeAllowed(file('Archiv.ZIP', ''), ['*.zip'])).toBe(true)
    expect(typeAllowed(file('archiv.tar', ''), ['*.zip'])).toBe(false)
    expect(typeAllowed(file('README', ''), ['readme'])).toBe(true)
  })

  it('leaves a file without a reported type to the server where MIME types are accepted', () => {
    expect(typeAllowed(file('daten.csv', ''), ['text/csv'])).toBe(true)
    expect(typeAllowed(file('notiz.md', ''), ['text/*', '*.zip'])).toBe(true)
    // Only file patterns: the name decides.
    expect(typeAllowed(file('notiz.md', ''), ['*.zip', '*.csv'])).toBe(false)
  })

  it('leaves a file whose extension is the subtype of an accepted MIME type to the server', () => {
    expect(typeAllowed(file('daten.csv', 'application/vnd.ms-excel'), ['text/csv'])).toBe(true)
    expect(typeAllowed(file('DATEN.CSV', 'application/vnd.ms-excel'), ['Text/Csv'])).toBe(true)
    expect(typeAllowed(file('daten.xls', 'application/vnd.ms-excel'), ['text/csv'])).toBe(false)
    expect(typeAllowed(file('csv', 'application/vnd.ms-excel'), ['text/csv'])).toBe(false)
    expect(typeAllowed(file('daten.csv', 'application/vnd.ms-excel'), ['*.zip'])).toBe(false)
  })

  it('refuses a file whose type and name both speak against it', () => {
    const modelReadable = ['image/png', 'image/jpeg', 'image/gif', 'image/webp', 'application/pdf']
    expect(typeAllowed(file('notiz.txt', 'text/plain'), modelReadable)).toBe(false)
    expect(typeAllowed(file('bild.png', 'image/png'), ['text/csv'])).toBe(false)
  })

  it('allows every type for no types or a pattern of all', () => {
    expect(typeAllowed(file('a.exe', ''), [])).toBe(true)
    expect(typeAllowed(file('a.exe', ''), ['*/*'])).toBe(true)
    expect(typeAllowed(file('a.exe', ''), ['image/png', '*.*'])).toBe(true)
    expect(typeAllowed(file('a.exe', 'application/x-msdownload'), ['*'])).toBe(true)
    expect(typeAllowed(file('a.exe', 'application/x-msdownload'), ['image/png', '*'])).toBe(true)
  })
})

describe('sizeLabel', () => {
  it('names the size in the largest unit it fills', () => {
    expect(sizeLabel(100, 'en')).toBe('100 B')
    expect(sizeLabel(10 * 1024 * 1024, 'en')).toBe('10 MB')
    expect(sizeLabel(1536, 'en')).toBe('1.5 KB')
    expect(sizeLabel(1023, 'en')).toBe('1023 B')
  })

  it('writes the decimal separator of the reader', () => {
    expect(sizeLabel(42_701, bundle('de').locale)).toBe('41,7 KB')
    expect(sizeLabel(42_701, bundle('en').locale)).toBe('41.7 KB')
  })
})

describe('selectAttachments', () => {
  const labels = bundle('en')
  const policy = {
    accept: 'text/csv,.zip',
    types: ['text/csv', '*.zip'],
    typeNames: ['CSV', 'ZIP'],
    maxFiles: 2,
    maxFileSize: 100,
    maxMessageSize: 150,
  }

  it('takes the files of the policy and refuses the others, each with its reason', () => {
    const { usable, problems } = selectAttachments(
      [file('a.csv', 'text/csv', 60), file('b.png', 'image/png'), file('c.zip', '', 101), file('d.zip', '', 60)],
      { count: 0, size: 0 },
      policy,
      labels,
    )
    expect(usable.map((f) => f.name)).toEqual(['a.csv', 'd.zip'])
    expect(problems).toEqual([
      `b.png: ${labels.typeNotAllowed('CSV, ZIP')}`,
      `c.zip: ${labels.largerThan('100 B')}`,
    ])
  })

  it('counts the files attached already against the number and the size of the message', () => {
    expect(selectAttachments([file('a.csv', 'text/csv')], { count: 2, size: 8 }, policy, labels).problems).toEqual([
      `a.csv: ${labels.atMostFiles(2)}`,
    ])
    expect(selectAttachments([file('a.csv', 'text/csv', 60)], { count: 1, size: 100 }, policy, labels).problems).toEqual([
      `a.csv: ${labels.messageLargerThan('150 B')}`,
    ])
  })

  it('names a maximum of one file in the singular', () => {
    const one = { ...policy, maxFiles: 1 }
    const refusal = (language: 'de' | 'en', limits: typeof policy) =>
      selectAttachments([file('a.csv', 'text/csv')], { count: limits.maxFiles, size: 0 }, limits, bundle(language)).problems
    expect(refusal('en', one)).toEqual(['a.csv: at most 1 file'])
    expect(refusal('en', policy)).toEqual(['a.csv: at most 2 files'])
    expect(refusal('de', one)).toEqual(['a.csv: höchstens 1 Datei'])
    expect(refusal('de', policy)).toEqual(['a.csv: höchstens 2 Dateien'])
  })

  it('refuses no file for its type where every type is allowed', () => {
    for (const types of [[], ['*/*'], ['*.*'], ['*'], ['text/csv', '*/*']]) {
      const all = { ...policy, accept: '', types, typeNames: [] }
      const { usable, problems } = selectAttachments(
        [file('programm.exe', ''), file('notiz.txt', 'text/plain')],
        { count: 0, size: 0 },
        all,
        labels,
      )
      expect(usable.map((f) => f.name)).toEqual(['programm.exe', 'notiz.txt'])
      expect(problems).toEqual([])
    }
  })

  it('refuses every file where the conversation takes none', () => {
    const none = { ...policy, maxFiles: 0 }
    expect(selectAttachments([file('a.csv', 'text/csv')], { count: 0, size: 0 }, none, labels).problems).toEqual([
      `a.csv: ${labels.noAttachments}`,
    ])
  })
})
