import { Sparkles } from 'lucide-react'
import { Card, EmptyState } from '@/components/ui/Card'
import { useBusinessContext } from '@/features/business/BusinessPages'
import { AssistantChat } from './AssistantChat'

/** Assistente de análise: respostas baseadas SOMENTE nos dados reais do negócio. */
export function AnalyticsAssistantPage() {
  const { business, isAdmin } = useBusinessContext()
  if (!isAdmin) {
    return <Card><EmptyState title="Acesso restrito" description="A análise inteligente é exclusiva para administradores." /></Card>
  }
  return (
    <Card className="overflow-hidden">
      <div className="flex items-center gap-3 border-b border-border bg-gradient-to-r from-deep-600/8 to-violet-600/10 px-5 py-4">
        <span className="grid size-9 place-items-center rounded-xl bg-gradient-to-br from-deep-600 to-violet-600 text-white">
          <Sparkles className="size-4" aria-hidden="true" />
        </span>
        <div>
          <h2 className="font-semibold">Análise inteligente</h2>
          <p className="text-sm text-muted">Respostas calculadas a partir dos dados reais de {business.name}.</p>
        </div>
      </div>
      <div className="h-[65dvh]">
        <AssistantChat businessId={business.id} kind="ANALYTICS" />
      </div>
    </Card>
  )
}
