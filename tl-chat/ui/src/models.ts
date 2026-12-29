import type { bundle } from './i18n'
import type { ModelOption } from './types'

type Labels = ReturnType<typeof bundle>

/**
 * A model id written the way a person would say it.
 *
 * The capabilities endpoint has no display name - the model catalogue records ids and limits, not
 * labels - so the id is the only source, and it is well formed enough to read: segments separated
 * by dashes, the trailing ones a version. "claude-sonnet-4-6" becomes "Claude Sonnet 4.6". An id
 * that does not fit the shape is shown as it is rather than mangled.
 */
export function modelLabel(id: string): string {
  if (!id) return ''
  // A trailing eight-digit segment is the catalogue's release date, not part of the name:
  // "claude-haiku-4-5-20251001" is Haiku 4.5, not Haiku 4.5.20251001.
  const parts = id.replace(/-\d{8}$/, '').split('-')
  const words: string[] = []
  const version: string[] = []
  for (const part of parts) {
    if (/^\d+$/.test(part) && words.length > 0) {
      version.push(part)
      continue
    }
    if (version.length > 0) {
      // A word after the version number is part of the name again, e.g. "gpt-4-turbo".
      words.push(...version.splice(0), capitalize(part))
      continue
    }
    words.push(capitalize(part))
  }
  const name = words.join(' ')
  return version.length ? `${name} ${version.join('.')}` : name
}

function capitalize(word: string): string {
  if (!word) return word
  // Known acronyms stay upper case; everything else gets one capital.
  if (/^(gpt|xai|ai|llm|o\d+)$/i.test(word)) return word.toUpperCase()
  return word.charAt(0).toUpperCase() + word.slice(1)
}

/** The effort of a turn whose sender chooses none: nothing is sent. */
export const DEFAULT_EFFORT = ''

/** The effort levels the given model offers, empty when it offers none. */
export function effortLevelsOf(models: ModelOption[], modelId: string): string[] {
  return models.find((item) => item.id === modelId)?.effortLevels ?? []
}

/**
 * An effort level in the reader's language.
 *
 * The levels are names of the scale of the server and never reach the user: they are keys into the
 * bundle, so "high" reads as "Lang" in a German UI rather than as "High". The empty level is the
 * default: the setting of the agent, or what the model does by itself.
 */
export function effortLabel(level: string, labels: Labels): string {
  switch (level) {
    case DEFAULT_EFFORT:
      return labels.defaultValue
    case 'none':
      return labels.effortNone
    case 'minimal':
      return labels.effortMinimal
    case 'low':
      return labels.effortLow
    case 'medium':
      return labels.effortMedium
    case 'high':
      return labels.effortHigh
    case 'xhigh':
      return labels.effortXhigh
    case 'max':
      return labels.effortMax
    default:
      return level
  }
}

/**
 * What to call an agent in front of the user.
 *
 * Its display name when its definition carries one, and its identifier otherwise - which is the name
 * whoever defined the agent chose, and the only thing there is to show.
 */
export function agentLabel(name: string, agents: { name: string; label?: string }[]): string {
  if (!name) return ''
  return agents.find((item) => item.name === name)?.label || name
}

/**
 * The models worth offering for the agent that is selected.
 *
 * The payload lists every model the account may choose with *some* agent it may run, because the
 * menu is fetched once and the agent changes without another round trip. Two agents with different
 * assigned models therefore put a model in the list that is refused for the other one - so the list
 * is narrowed here: what the account's roles grant, plus the selected agent's own model, which is
 * never a choice and always accepted.
 */
export function modelsFor(
  models: ModelOption[],
  agentModel: string | undefined,
): ModelOption[] {
  return models.filter((item) => item.grantedToRole !== false || item.id === agentModel)
}
