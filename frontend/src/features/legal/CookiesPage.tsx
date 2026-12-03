import { CircleCheck, Lock } from 'lucide-react'
import { useId, useState } from 'react'
import { Link } from 'react-router-dom'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { useToast } from '@/components/ui/Toast'
import { useConsent } from '@/lib/consent'
import { LegalDocument, LegalTable, type LegalSection } from './LegalDocument'

function Preferences() {
  const { consent, save } = useConsent()
  const [vlibras, setVlibras] = useState(consent.vlibras)
  const toast = useToast()
  const vlibrasId = useId()
  const changed = vlibras !== consent.vlibras || !consent.decidedAt

  return (
    <Card className="my-4 p-5">
      <h3 className="text-base font-semibold text-fg">Suas preferências</h3>
      <ul className="mt-4 divide-y divide-border">
        <li className="flex items-start justify-between gap-4 py-3">
          <div>
            <p className="font-medium text-fg">Essenciais</p>
            <p className="mt-0.5 text-sm text-muted">Sessão de login e proteção dos formulários. Sem eles, o site não funciona.</p>
          </div>
          <span className="inline-flex shrink-0 items-center gap-1.5 rounded-full bg-surface-2 px-2.5 py-1 text-xs font-medium text-muted">
            <Lock className="size-3.5" aria-hidden="true" /> Sempre ativos
          </span>
        </li>
        <li className="flex items-start justify-between gap-4 py-3">
          <div>
            <label htmlFor={vlibrasId} className="font-medium text-fg">Tradutor de Libras (VLibras)</label>
            <p id={`${vlibrasId}-desc`} className="mt-0.5 text-sm text-muted">
              Widget de acessibilidade carregado dos servidores do Governo Federal (gov.br).
            </p>
          </div>
          <button
            id={vlibrasId}
            type="button"
            role="switch"
            aria-checked={vlibras}
            aria-describedby={`${vlibrasId}-desc`}
            onClick={() => setVlibras((v) => !v)}
            className={`relative mt-0.5 inline-flex h-7 w-12 shrink-0 items-center rounded-full border transition-colors ${
              vlibras ? 'border-primary bg-primary' : 'border-border bg-surface-2'
            }`}
          >
            <span className="sr-only">{vlibras ? 'Ativado' : 'Desativado'}</span>
            <span
              aria-hidden="true"
              className={`inline-block size-5 rounded-full bg-white shadow transition-transform ${vlibras ? 'translate-x-6' : 'translate-x-1'}`}
            />
          </button>
        </li>
      </ul>
      <div className="mt-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <p className="text-sm text-subtle" aria-live="polite">
          {consent.decidedAt
            ? `Escolha salva em ${new Date(consent.decidedAt).toLocaleDateString('pt-BR')}.`
            : 'Você ainda não salvou uma escolha.'}
        </p>
        <Button
          size="sm"
          disabled={!changed}
          icon={<CircleCheck className="size-4" aria-hidden="true" />}
          onClick={() => {
            save({ vlibras })
            toast.success('Preferências salvas.')
          }}
        >
          Salvar preferências
        </Button>
      </div>
    </Card>
  )
}

const sections: LegalSection[] = [
  {
    id: 'o-que-sao',
    title: 'O que são cookies',
    content: (
      <p>
        Cookies são pequenos arquivos que o site guarda no seu navegador. O armazenamento local (localStorage e
        sessionStorage) funciona de forma parecida. Usamos essas tecnologias apenas para o site funcionar e para lembrar
        preferências que você escolheu.
      </p>
    ),
  },
  {
    id: 'essenciais',
    title: 'Cookies essenciais',
    content: (
      <>
        <p>São necessários para o login e para a segurança. Por isso, não podem ser desativados.</p>
        <LegalTable
          caption="Cookies essenciais usados pelo AgendAI"
          columns={['Nome', 'Para que serve', 'Duração']}
          rows={[
            ['agendai_at', 'Mantém você conectado. Inacessível a scripts (HttpOnly).', '15 minutos, renovado automaticamente.'],
            ['agendai_rt', 'Renova a sessão sem pedir a senha de novo. Inacessível a scripts (HttpOnly).', 'Até 7 dias sem uso, com limite de 30 dias.'],
            ['XSRF-TOKEN', 'Protege os formulários contra envios forjados por outros sites (CSRF).', 'Até fechar o navegador.'],
          ]}
        />
      </>
    ),
  },
  {
    id: 'armazenamento',
    title: 'Armazenamento local',
    content: (
      <LegalTable
        caption="Dados guardados no armazenamento local do navegador"
        columns={['Nome', 'Para que serve', 'Duração']}
        rows={[
          ['agendai-theme', 'Lembra o tema escolhido (claro, escuro ou automático).', 'Até você limpar os dados do site.'],
          ['agendai-consent', 'Lembra suas escolhas nesta página.', 'Até você limpar os dados do site.'],
          ['agendai-chat:…', 'Retoma a conversa aberta com o assistente.', 'Até fechar a aba.'],
        ]}
      />
    ),
  },
  {
    id: 'terceiros',
    title: 'Recursos de terceiros',
    content: (
      <>
        <p>
          <strong>VLibras:</strong> tradutor de Português para Libras mantido pelo Governo Federal. Quando ativo, seu navegador
          baixa o widget de vlibras.gov.br. Esse serviço recebe dados técnicos da conexão, como endereço IP, e pode guardar
          informações próprias no navegador, conforme as regras do gov.br. O AgendAI não controla nem recebe esses dados.
        </p>
        <p>
          O VLibras vem ativado por ser um recurso de acessibilidade previsto na Lei Brasileira de Inclusão (Lei 13.146/2015).
          Você pode desativá-lo abaixo.
        </p>
        <p>Não usamos cookies de publicidade, de redes sociais nem de análise de navegação.</p>
      </>
    ),
  },
  {
    id: 'preferencias',
    title: 'Gerenciar preferências',
    content: (
      <>
        <Preferences />
        <p>
          Você também pode apagar ou bloquear cookies nas configurações do navegador. Se bloquear os cookies essenciais, não
          será possível entrar na sua conta.
        </p>
      </>
    ),
  },
  {
    id: 'contato',
    title: 'Dúvidas',
    content: (
      <p>
        Veja também a <Link to="/privacidade">Política de Privacidade</Link> ou fale conosco pelo{' '}
        <Link to="/contato?assunto=PRIVACIDADE">canal de contato</Link>.
      </p>
    ),
  },
]

export function CookiesPage() {
  return (
    <LegalDocument
      title="Política de Cookies"
      intro={<p>Quais cookies e dados de navegador o AgendAI usa, para quê, e como você controla suas preferências.</p>}
      sections={sections}
    />
  )
}
