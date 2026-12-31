import { HeadName, HeadPart, React, useHeadTitle, useOfferedHead, VisibleText, visibleString } from 'tl-react-bridge'

/**
 * The head of a conversation: its title, a caption and the commands of the view.
 *
 * Where an element above the conversation offers its head - the bar over the detail on a phone, a dock
 * that fills the window -, the parts stand there. Otherwise the conversation has a head of its own above
 * the transcript.
 */
export function ConversationHead({
  controlId,
  title,
  caption,
  end,
}: {
  /** The control of the conversation, to which a head is offered. */
  controlId: string
  title: string
  caption?: React.ReactNode
  /** The commands. */
  end?: React.ReactNode
}) {
  const head = useOfferedHead(controlId)
  useHeadTitle(head, true)

  if (head) {
    return (
      <>
        <HeadPart head={head} place="title">
          <HeadName title={visibleString(title)}>
            <VisibleText text={title} />
          </HeadName>
        </HeadPart>
        <HeadPart head={head} place="end">
          {caption ? <div className="thread-bar-caption">{caption}</div> : null}
          {end ? <div className="tl-head-bar__actions">{end}</div> : null}
        </HeadPart>
      </>
    )
  }
  return (
    <div className="thread-bar">
      <h1 title={visibleString(title)}>
        <VisibleText text={title} />
      </h1>
      {caption ? <div className="thread-bar-caption">{caption}</div> : null}
      {end ? <div className="thread-bar-end">{end}</div> : null}
    </div>
  )
}
