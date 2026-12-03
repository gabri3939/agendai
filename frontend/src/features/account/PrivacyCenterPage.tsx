import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Cookie, Download, FileText, MessageSquareText, PencilLine, Trash2, TriangleAlert } from 'lucide-react'
import { useState, type ComponentType, type ReactNode } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { ApiError, errorMessage } from '@/api/client'
import { meApi } from '@/api/endpoints'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card, PageHeader } from '@/components/ui/Card'
import { Dialog } from '@/components/ui/Dialog'
import { Input } from '@/components/ui/Field'
import { useToast } from '@/components/ui/Toast'
import { Notice } from '@/features/auth/AuthLayout'
import { ME_KEY } from '@/features/auth/session'

function RightCard({ icon: Icon, title, children, action }: {
  icon: ComponentType<{ className?: string }>
  title: string
  children: ReactNode
  action: ReactNode
}) {
  return (
    <Card className="flex flex-col p-5">
      <div className="flex items-start gap-3">
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent">
          <Icon className="size-5" aria-hidden="true" />
        </span>
        <div className="min-w-0">
          <h2 className="text-base font-semibold">{title}</h2>
          <div className="mt-1 text-sm text-muted">{children}</div>
        </div>
      </div>
      <div className="mt-4 flex flex-1 items-end">{action}</div>
    </Card>
  )
}

/** Baixa o JSON gerado pelo servidor como arquivo, sem abrir nova janela. */
function downloadJson(data: unknown) {
  const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `agendai-meus-dados-${new Date().toISOString().slice(0, 10)}.json`
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

export function PrivacyCenterPage() {
  const toast = useToast()
  const exportData = useMutation({
    mutationFn: meApi.exportData,
    onSuccess: (data) => {
      downloadJson(data)
      toast.success('Arquivo com seus dados baixado.')
    },
    onError: (e) => toast.error(errorMessage(e)),
  })
  const [deleting, setDeleting] = useState(false)

  return (
    <>
      <PageHeader
        title="Privacidade e meus dados"
        description="Exerça seus direitos previstos na Lei Geral de Proteção de Dados (LGPD)."
      />
      <div className="grid gap-4 md:grid-cols-2">
        <RightCard
          icon={Download}
          title="Acessar e levar seus dados"
          action={
            <Button
              variant="secondary"
              loading={exportData.isPending}
              icon={<Download className="size-4" aria-hidden="true" />}
              onClick={() => exportData.mutate()}
            >
              Baixar meus dados
            </Button>
          }
        >
          Arquivo JSON com conta, agendamentos, conversas com o assistente, sessões e registros de segurança. Serve como cópia
          e para levar seus dados a outro serviço.
        </RightCard>
        <RightCard
          icon={PencilLine}
          title="Corrigir dados"
          action={<ButtonLink to="/app/perfil" variant="secondary">Editar perfil</ButtonLink>}
        >
          Nome e celular podem ser alterados no perfil. Para corrigir o e-mail ou outro dado, use o canal de contato.
        </RightCard>
        <RightCard
          icon={MessageSquareText}
          title="Outros pedidos"
          action={<ButtonLink to="/contato?assunto=DIREITOS_TITULAR" variant="secondary">Abrir pedido</ButtonLink>}
        >
          Informação sobre compartilhamento, oposição a um tratamento, revisão de decisões ou qualquer outro direito. Resposta
          em até 15 dias.
        </RightCard>
        <RightCard
          icon={Cookie}
          title="Cookies e VLibras"
          action={<ButtonLink to="/cookies#preferencias" variant="secondary">Gerenciar preferências</ButtonLink>}
        >
          Veja os cookies usados e ative ou desative o tradutor de Libras.
        </RightCard>
      </div>

      <p className="mt-6 flex items-center gap-2 text-sm text-muted">
        <FileText className="size-4 shrink-0" aria-hidden="true" />
        <span>
          Detalhes na <Link to="/privacidade" className="font-medium text-primary underline underline-offset-2">Política de Privacidade</Link>.
        </span>
      </p>

      <Card className="mt-8 border-danger/30 p-5">
        <div className="flex items-start gap-3">
          <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-danger-soft text-danger">
            <Trash2 className="size-5" aria-hidden="true" />
          </span>
          <div className="min-w-0">
            <h2 className="text-base font-semibold">Excluir minha conta</h2>
            <p className="mt-1 text-sm text-muted">
              Apaga seu nome, e-mail, celular, senha, sessões e conversas, e cancela seus agendamentos futuros. Não é possível
              desfazer.
            </p>
            <Button variant="danger" className="mt-4" onClick={() => setDeleting(true)}>
              Excluir conta
            </Button>
          </div>
        </div>
      </Card>

      <DeleteAccountDialog open={deleting} onClose={() => setDeleting(false)} />
    </>
  )
}

function DeleteAccountDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const toast = useToast()

  const remove = useMutation({
    mutationFn: () => meApi.deleteAccount(password),
    onSuccess: () => {
      queryClient.clear()
      queryClient.setQueryData(ME_KEY, null)
      toast.success('Sua conta foi excluída. Enviamos uma confirmação por e-mail.')
      navigate('/', { replace: true })
    },
  })

  const close = () => {
    if (remove.isPending) return
    setPassword('')
    setConfirmation('')
    remove.reset()
    onClose()
  }

  const ready = password.length > 0 && confirmation.trim().toUpperCase() === 'EXCLUIR'
  const passwordError = remove.error instanceof ApiError && remove.error.code === 'INVALID_CURRENT_PASSWORD'

  return (
    <Dialog
      open={open}
      onClose={close}
      title="Excluir conta"
      description="Esta ação é definitiva."
      footer={
        <>
          <Button variant="secondary" onClick={close} disabled={remove.isPending}>Cancelar</Button>
          <Button variant="danger" form="excluir-conta" type="submit" disabled={!ready} loading={remove.isPending}>
            Excluir definitivamente
          </Button>
        </>
      }
    >
      <form
        id="excluir-conta"
        noValidate
        className="space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          if (ready) remove.mutate()
        }}
      >
        <Notice tone="info">
          <span className="flex gap-2">
            <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
            <span>
              Os atendimentos já realizados continuam no histórico dos estabelecimentos, sem identificar você. Se você for o único
              administrador de um negócio, convide outro administrador antes.
            </span>
          </span>
        </Notice>
        {remove.isError && !passwordError && <Notice tone="danger">{errorMessage(remove.error)}</Notice>}
        <Input
          label="Senha atual"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={passwordError ? 'Senha incorreta.' : undefined}
        />
        <Input
          label="Digite EXCLUIR para confirmar"
          autoComplete="off"
          autoCapitalize="characters"
          value={confirmation}
          onChange={(e) => setConfirmation(e.target.value)}
        />
      </form>
    </Dialog>
  )
}
