const INLINE_PATTERN =
  /(\*\*[^*]+\*\*|\*[^*]+\*|_[^_\n]+_|`[^`]+`|\[[^\]]+\]\([^)]+\))/

function safeHref(rawUrl) {
  const url = String(rawUrl || '').trim()
  if (/^(https?:\/\/|mailto:|\/)/i.test(url)) {
    return url
  }
  return null
}

function renderInline(text, keyPrefix, depth = 0) {
  if (!text) {
    return []
  }
  const parts = String(text).split(
    /(\*\*[^*]+\*\*|\*[^*]+\*|_[^_\n]+_|`[^`]+`|\[[^\]]+\]\([^)]+\))/g,
  )
  return parts.filter((part) => part !== '').map((part, index) => {
    const key = `${keyPrefix}-${depth}-${index}`
    if (part.startsWith('**') && part.endsWith('**') && part.length > 4) {
      return (
        <strong key={key}>
          {renderInline(part.slice(2, -2), key, depth + 1)}
        </strong>
      )
    }
    if (part.startsWith('`') && part.endsWith('`') && part.length > 2) {
      return <code key={key}>{part.slice(1, -1)}</code>
    }
    const linkMatch = part.match(/^\[([^\]]+)\]\(([^)]+)\)$/)
    if (linkMatch) {
      const href = safeHref(linkMatch[2])
      if (!href) {
        return <span key={key}>{linkMatch[1]}</span>
      }
      const external = /^https?:\/\//i.test(href)
      return (
        <a
          key={key}
          href={href}
          target={external ? '_blank' : undefined}
          rel={external ? 'noreferrer noopener' : undefined}
        >
          {linkMatch[1]}
        </a>
      )
    }
    if (
      (part.startsWith('*') && part.endsWith('*') && part.length > 2) ||
      (part.startsWith('_') && part.endsWith('_') && part.length > 2)
    ) {
      return <em key={key}>{renderInline(part.slice(1, -1), key, depth + 1)}</em>
    }
    if (part.startsWith('[') && part.includes('](')) {
      // Keep malformed-looking markdown as plain safe text.
      return <span key={key}>{part}</span>
    }
    return <span key={key}>{part}</span>
  })
}

function parseMarkdown(source) {
  const lines = String(source).replace(/\r\n?/g, '\n').split('\n')
  const blocks = []
  let index = 0
  let blockKey = 0

  while (index < lines.length) {
    const line = lines[index]

    if (!line.trim()) {
      index += 1
      continue
    }

    if (line.trim().startsWith('```')) {
      const codeLines = []
      index += 1
      while (index < lines.length && !lines[index].trim().startsWith('```')) {
        codeLines.push(lines[index])
        index += 1
      }
      if (index < lines.length) {
        index += 1
      }
      blocks.push(
        <pre key={`md-${blockKey++}`}>
          <code>{codeLines.join('\n')}</code>
        </pre>,
      )
      continue
    }

    const headingMatch = line.match(/^(#{1,6})\s+(.*)$/)
    if (headingMatch) {
      const level = Math.min(6, headingMatch[1].length)
      const content = headingMatch[2].trim()
      const headingKey = `md-${blockKey++}`
      if (level === 1) {
        blocks.push(<h1 key={headingKey}>{renderInline(content, headingKey)}</h1>)
      } else if (level === 2) {
        blocks.push(<h2 key={headingKey}>{renderInline(content, headingKey)}</h2>)
      } else if (level === 3) {
        blocks.push(<h3 key={headingKey}>{renderInline(content, headingKey)}</h3>)
      } else if (level === 4) {
        blocks.push(<h4 key={headingKey}>{renderInline(content, headingKey)}</h4>)
      } else if (level === 5) {
        blocks.push(<h5 key={headingKey}>{renderInline(content, headingKey)}</h5>)
      } else {
        blocks.push(<h6 key={headingKey}>{renderInline(content, headingKey)}</h6>)
      }
      index += 1
      continue
    }

    if (/^(-{3,}|\*{3,}|_{3,})$/.test(line.trim())) {
      blocks.push(<hr key={`md-${blockKey++}`} />)
      index += 1
      continue
    }

    if (line.trim().startsWith('>')) {
      const quoteLines = []
      while (index < lines.length && lines[index].trim().startsWith('>')) {
        quoteLines.push(lines[index].replace(/^\s*>\s?/, ''))
        index += 1
      }
      const quoteKey = `md-${blockKey++}`
      blocks.push(
        <blockquote key={quoteKey}>
          {quoteLines.map((quoteLine, quoteIndex) => (
            <p key={`${quoteKey}-${quoteIndex}`}>
              {renderInline(quoteLine, `${quoteKey}-${quoteIndex}`)}
            </p>
          ))}
        </blockquote>,
      )
      continue
    }

    if (/^[-*+]\s+/.test(line)) {
      const items = []
      while (index < lines.length && /^[-*+]\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^[-*+]\s+/, ''))
        index += 1
      }
      const listKey = `md-${blockKey++}`
      blocks.push(
        <ul key={listKey}>
          {items.map((item, itemIndex) => (
            <li key={`${listKey}-${itemIndex}`}>
              {renderInline(item, `${listKey}-${itemIndex}`)}
            </li>
          ))}
        </ul>,
      )
      continue
    }

    if (/^\d+\.\s+/.test(line)) {
      const items = []
      while (index < lines.length && /^\d+\.\s+/.test(lines[index])) {
        items.push(lines[index].replace(/^\d+\.\s+/, ''))
        index += 1
      }
      const listKey = `md-${blockKey++}`
      blocks.push(
        <ol key={listKey}>
          {items.map((item, itemIndex) => (
            <li key={`${listKey}-${itemIndex}`}>
              {renderInline(item, `${listKey}-${itemIndex}`)}
            </li>
          ))}
        </ol>,
      )
      continue
    }

    const paragraphLines = []
    while (
      index < lines.length &&
      lines[index].trim() &&
      !/^(#{1,6})\s+/.test(lines[index]) &&
      !/^[-*+]\s+/.test(lines[index]) &&
      !/^\d+\.\s+/.test(lines[index]) &&
      !lines[index].trim().startsWith('```') &&
      !lines[index].trim().startsWith('>') &&
      !/^(-{3,}|\*{3,}|_{3,})$/.test(lines[index].trim())
    ) {
      paragraphLines.push(lines[index])
      index += 1
    }
    const paragraphKey = `md-${blockKey++}`
    blocks.push(
      <p key={paragraphKey}>
        {renderInline(paragraphLines.join(' '), paragraphKey)}
      </p>,
    )
  }

  return blocks
}

function Markdown({ source }) {
  if (!source || !String(source).trim()) {
    return null
  }
  return <div className="markdown-body">{parseMarkdown(source)}</div>
}

export default Markdown
