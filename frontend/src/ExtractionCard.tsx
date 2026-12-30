import type { Extraction } from './api'

/** Shows the typed record that the backend made from a customer message. */
export function ExtractionCard({ extraction }: { extraction: Extraction }) {
  const { request, attempts, promptTokens, completionTokens } = extraction
  return (
    <section className="extraction" aria-label="Extracted details">
      <dl>
        <dt>Intent</dt>
        <dd>{request.intent}</dd>
        <dt>Order</dt>
        <dd>{request.orderNumber ?? 'Not given'}</dd>
        <dt>Product</dt>
        <dd>{request.product ?? 'Not given'}</dd>
        <dt>Summary</dt>
        <dd>{request.summary}</dd>
      </dl>
      <small>
        {promptTokens} tokens in, {completionTokens} out, attempts: {attempts}
      </small>
    </section>
  )
}
