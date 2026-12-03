import {
  ArrowRight,
  BellRing,
  Bot,
  CalendarCheck,
  CalendarClock,
  ChartColumn,
  Clock,
  Lock,
  MessageSquare,
  ShieldCheck,
  Smartphone,
  Sparkles,
  UserPlus,
  Users,
  Zap,
} from 'lucide-react'
import type { ComponentType, ReactNode } from 'react'
import { ButtonLink } from '@/components/ui/Button'
import { useMe } from '@/features/auth/session'
import { ChatDemo } from './ChatDemo'

type Icon = ComponentType<{ className?: string }>

export function LandingPage() {
  const { data: me } = useMe()
  return (
    <>
      <Hero signedIn={!!me} />
      <Benefits />
      <Assistant />
      <HowItWorks />
      <ForBusinesses />
      <Security />
      <FinalCta signedIn={!!me} />
    </>
  )
}

function Hero({ signedIn }: { signedIn: boolean }) {
  return (
    <section className="grid-glow relative overflow-hidden border-b border-border">
      <div className="mx-auto grid max-w-6xl items-center gap-12 px-4 pt-14 pb-20 sm:px-6 lg:grid-cols-[1.1fr_0.9fr] lg:pt-24 lg:pb-28">
        <div className="animate-rise">
          <span className="inline-flex items-center gap-2 rounded-full border border-border bg-surface/80 px-3 py-1 text-xs font-medium text-muted backdrop-blur">
            <Sparkles className="size-3.5 text-accent" aria-hidden="true" /> Agendamento com inteligência artificial
          </span>
          <h1 className="mt-5 text-4xl leading-[1.08] font-semibold sm:text-5xl lg:text-[3.6rem]">
            Sua agenda cheia,{' '}
            <span className="bg-gradient-to-r from-deep-500 via-deep-400 to-violet-500 bg-clip-text text-transparent">
              sem conflitos
            </span>{' '}
            e sem trabalho manual.
          </h1>
          <p className="mt-5 max-w-xl text-base text-muted sm:text-lg">
            O AgendAI organiza serviços, profissionais e horários do seu negócio. Seus clientes agendam em segundos — pelo
            site ou conversando com um assistente que consulta a sua disponibilidade real.
          </p>
          <div className="mt-8 flex flex-col gap-3 sm:flex-row">
            <ButtonLink to={signedIn ? '/app/negocios/novo' : '/cadastro'} size="lg" variant="accent" icon={<Zap className="size-4" />}>
              {signedIn ? 'Cadastrar meu negócio' : 'Começar grátis'}
            </ButtonLink>
            <ButtonLink to="/explorar" size="lg" variant="secondary">
              Quero agendar um horário <ArrowRight className="size-4" aria-hidden="true" />
            </ButtonLink>
          </div>
          <ul className="mt-8 flex flex-wrap gap-x-6 gap-y-2 text-sm text-muted">
            {['Sem reservas duplicadas', 'Funciona no celular', 'Dados protegidos'].map((t) => (
              <li key={t} className="flex items-center gap-2">
                <CalendarCheck className="size-4 text-success" aria-hidden="true" /> {t}
              </li>
            ))}
          </ul>
        </div>

        <div className="relative mx-auto w-full max-w-md animate-fade-in lg:my-8">
          <ChatDemo />
          <FloatingCard className="-top-14 -left-12 hidden lg:flex" icon={CalendarCheck} title="16:00 confirmado" subtitle="Corte · Ana" />
          <FloatingCard
            className="-right-10 -bottom-14 hidden [animation-delay:1.5s] lg:flex"
            icon={ShieldCheck}
            title="Zero conflitos"
            subtitle="Horário validado no servidor"
          />
        </div>
      </div>
    </section>
  )
}

function FloatingCard({ icon: I, title, subtitle, className }: { icon: Icon; title: string; subtitle: string; className?: string }) {
  return (
    <div
      aria-hidden="true"
      className={`absolute animate-float items-center gap-3 rounded-2xl border border-border bg-surface/95 px-4 py-3 shadow-[var(--shadow-lift)] backdrop-blur ${className}`}
    >
      <span className="grid size-9 place-items-center rounded-xl bg-success-soft text-success">
        <I className="size-4" />
      </span>
      <div>
        <p className="text-sm font-semibold">{title}</p>
        <p className="text-xs text-muted">{subtitle}</p>
      </div>
    </div>
  )
}

function Section({ id, eyebrow, title, description, children }: { id?: string; eyebrow: string; title: string; description?: string; children: ReactNode }) {
  return (
    <section id={id} className="scroll-mt-20 border-b border-border">
      <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6 lg:py-24">
        <div className="max-w-2xl">
          <p className="text-sm font-semibold text-accent">{eyebrow}</p>
          <h2 className="mt-2 text-3xl font-semibold sm:text-4xl">{title}</h2>
          {description && <p className="mt-4 text-base text-muted sm:text-lg">{description}</p>}
        </div>
        <div className="mt-12">{children}</div>
      </div>
    </section>
  )
}

function FeatureCard({ icon: I, title, children }: { icon: Icon; title: string; children: ReactNode }) {
  return (
    <div className="group rounded-[var(--radius-card)] border border-border bg-surface p-6 shadow-[var(--shadow-soft)] transition-[transform,box-shadow] duration-200 hover:-translate-y-0.5 hover:shadow-[var(--shadow-lift)]">
      <span className="grid size-11 place-items-center rounded-xl bg-gradient-to-br from-deep-600/12 to-violet-600/15 text-primary transition-colors group-hover:text-accent">
        <I className="size-5" aria-hidden="true" />
      </span>
      <h3 className="mt-4 text-base font-semibold">{title}</h3>
      <p className="mt-2 text-sm leading-relaxed text-muted">{children}</p>
    </div>
  )
}

function Benefits() {
  return (
    <Section eyebrow="Benefícios" title="Feito para o dia a dia de pequenos negócios" description="Menos mensagens para responder, menos faltas e nenhuma sobreposição na agenda.">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <FeatureCard icon={Clock} title="Agenda aberta 24h">Clientes marcam a qualquer hora, inclusive fora do expediente, sem depender de alguém para responder.</FeatureCard>
        <FeatureCard icon={ShieldCheck} title="Sem horários duplicados">Mesmo que duas pessoas tentem o mesmo horário ao mesmo tempo, só uma reserva é confirmada.</FeatureCard>
        <FeatureCard icon={Users} title="Equipe organizada">Cada profissional com seus serviços, expediente, intervalos e bloqueios.</FeatureCard>
        <FeatureCard icon={BellRing} title="Regras do seu jeito">Antecedência mínima, prazo de cancelamento e intervalo entre atendimentos definidos por você.</FeatureCard>
      </div>
    </Section>
  )
}

function Assistant() {
  const examples = [
    'Quero fazer um corte amanhã depois das 15h.',
    'Tem horário na sexta com a Ana?',
    'Quero marcar uma limpeza de pele no fim da tarde.',
    'Pode procurar o próximo horário livre?',
    'Quero cancelar meu agendamento de amanhã.',
  ]
  return (
    <Section
      id="assistente"
      eyebrow="Assistente de IA"
      title="Seus clientes agendam conversando"
      description="O assistente entende pedidos em linguagem natural, consulta a disponibilidade real do sistema e só confirma depois da aprovação explícita do cliente."
    >
      <div className="grid gap-10 lg:grid-cols-2">
        <ul className="space-y-3">
          {examples.map((e) => (
            <li key={e} className="flex items-start gap-3 rounded-2xl border border-border bg-surface px-4 py-3.5 text-sm shadow-[var(--shadow-soft)]">
              <MessageSquare className="mt-0.5 size-4 shrink-0 text-accent" aria-hidden="true" />
              <span>“{e}”</span>
            </li>
          ))}
        </ul>
        <div className="grid gap-4 sm:grid-cols-2">
          <FeatureCard icon={Bot} title="Entende o pedido">Identifica serviço, data, horário e profissional desejado. Se faltar algo, faz uma pergunta objetiva.</FeatureCard>
          <FeatureCard icon={CalendarClock} title="Só horários reais">Serviços, preços e horários vêm sempre do sistema — o assistente não inventa nada.</FeatureCard>
          <FeatureCard icon={CalendarCheck} title="Confirmação explícita">Nenhuma reserva ou cancelamento acontece sem o cliente confirmar os dados exatos.</FeatureCard>
          <FeatureCard icon={Sparkles} title="Alternativas na hora">Se o horário pedido estiver ocupado, sugere as opções livres mais próximas.</FeatureCard>
        </div>
      </div>
    </Section>
  )
}

function HowItWorks() {
  const steps = [
    { icon: UserPlus, title: 'Cadastre seu negócio', text: 'Informe serviços, preços, duração e horários de funcionamento.' },
    { icon: Users, title: 'Convide sua equipe', text: 'Cada profissional define o próprio expediente e os serviços que oferece.' },
    { icon: Smartphone, title: 'Compartilhe seu link', text: 'Clientes escolhem serviço, profissional e horário — pelo site ou pelo assistente.' },
    { icon: ChartColumn, title: 'Acompanhe tudo', text: 'Agenda diária e semanal, cancelamentos e desempenho do seu negócio.' },
  ]
  return (
    <Section id="como-funciona" eyebrow="Como funciona" title="Do cadastro ao primeiro agendamento em minutos">
      <ol className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {steps.map((s, i) => (
          <li key={s.title} className="relative rounded-[var(--radius-card)] border border-border bg-surface p-6 shadow-[var(--shadow-soft)]">
            <span className="font-display text-sm font-semibold text-accent">Passo {i + 1}</span>
            <s.icon className="mt-3 size-6 text-primary" aria-hidden="true" />
            <h3 className="mt-3 font-semibold">{s.title}</h3>
            <p className="mt-2 text-sm text-muted">{s.text}</p>
          </li>
        ))}
      </ol>
    </Section>
  )
}

function ForBusinesses() {
  return (
    <Section
      id="para-negocios"
      eyebrow="Para negócios"
      title="Tudo o que a sua recepção faz — sem fila no WhatsApp"
      description="Barbearias, salões, clínicas, estúdios e profissionais autônomos."
    >
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <FeatureCard icon={CalendarClock} title="Agenda visual">Visão diária e semanal por profissional, com horários ocupados, livres e bloqueados.</FeatureCard>
        <FeatureCard icon={Users} title="Profissionais e serviços">Um profissional oferece vários serviços, e um serviço pode ser feito por vários profissionais.</FeatureCard>
        <FeatureCard icon={Clock} title="Intervalos e bloqueios">Almoço, folgas e tempo de preparo entre atendimentos considerados automaticamente.</FeatureCard>
        <FeatureCard icon={UserPlus} title="Convites para a equipe">Adicione administradores e profissionais com segurança, por convite.</FeatureCard>
        <FeatureCard icon={ChartColumn} title="Indicadores">Agendamentos, cancelamentos, ocupação e faturamento estimado do período.</FeatureCard>
        <FeatureCard icon={Sparkles} title="Análise com IA">Pergunte “quais serviços tiveram mais procura este mês?” e receba respostas com base nos seus dados.</FeatureCard>
      </div>
    </Section>
  )
}

function Security() {
  return (
    <section className="border-b border-border bg-surface/60">
      <div className="mx-auto grid max-w-6xl items-center gap-8 px-4 py-16 sm:px-6 lg:grid-cols-[auto_1fr]">
        <span className="grid size-14 place-items-center rounded-2xl bg-success-soft text-success">
          <Lock className="size-6" aria-hidden="true" />
        </span>
        <div>
          <h2 className="text-2xl font-semibold">Segurança desde a primeira linha de código</h2>
          <p className="mt-2 max-w-3xl text-muted">
            Senhas com Argon2id, sessões em cookies protegidos, isolamento total entre negócios e validação de cada
            reserva no servidor. Os dados de um estabelecimento nunca são acessíveis por outro.
          </p>
        </div>
      </div>
    </section>
  )
}

function FinalCta({ signedIn }: { signedIn: boolean }) {
  return (
    <section>
      <div className="mx-auto max-w-6xl px-4 py-20 sm:px-6">
        <div className="relative overflow-hidden rounded-[2rem] bg-gradient-to-br from-graphite-900 via-deep-900 to-violet-600/90 px-6 py-14 text-center text-white sm:px-12">
          <h2 className="text-3xl font-semibold sm:text-4xl">Pronto para automatizar sua agenda?</h2>
          <p className="mx-auto mt-3 max-w-xl text-white/75">Crie sua conta, cadastre seus serviços e comece a receber agendamentos hoje.</p>
          <div className="mt-8 flex flex-col justify-center gap-3 sm:flex-row">
            <ButtonLink to={signedIn ? '/app/negocios/novo' : '/cadastro'} size="lg" className="bg-white! text-graphite-900! shadow-none hover:bg-white/90!">
              {signedIn ? 'Cadastrar meu negócio' : 'Criar conta grátis'}
            </ButtonLink>
            <ButtonLink to="/explorar" size="lg" variant="ghost" className="text-white hover:bg-white/10 hover:text-white">
              Explorar negócios
            </ButtonLink>
          </div>
        </div>
      </div>
    </section>
  )
}
