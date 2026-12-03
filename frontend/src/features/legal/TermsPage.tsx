import { Link } from 'react-router-dom'
import { CONTROLLER } from './legal'
import { LegalDocument, type LegalSection } from './LegalDocument'

const sections: LegalSection[] = [
  {
    id: 'aceitacao',
    title: 'Aceitação',
    content: (
      <p>
        Estes Termos regulam o uso do AgendAI, plataforma operada por {CONTROLLER}. Ao criar uma conta, você declara que leu e
        aceita estes Termos e a <Link to="/privacidade">Política de Privacidade</Link>. A data e a versão do aceite ficam
        registradas na sua conta. Se não concordar, não utilize a plataforma.
      </p>
    ),
  },
  {
    id: 'servico',
    title: 'O que o AgendAI oferece',
    content: (
      <>
        <p>O AgendAI permite que:</p>
        <ul>
          <li>clientes encontrem estabelecimentos, consultem serviços e horários livres, agendem, remarquem e cancelem;</li>
          <li>estabelecimentos cadastrem serviços, preços, profissionais, horários de funcionamento e bloqueios de agenda;</li>
          <li>clientes e administradores usem um assistente de inteligência artificial para agendar ou consultar indicadores.</li>
        </ul>
        <p>
          O AgendAI <strong>não processa pagamentos</strong>. Preço, forma de pagamento e cobrança são combinados diretamente
          entre o cliente e o estabelecimento.
        </p>
      </>
    ),
  },
  {
    id: 'conta',
    title: 'Sua conta',
    content: (
      <ul>
        <li>Para criar uma conta, você precisa ter 18 anos ou mais e informar dados verdadeiros.</li>
        <li>A conta é pessoal. Guarde sua senha em sigilo e avise pelo canal de contato se suspeitar de acesso indevido.</li>
        <li>Você é responsável pelas ações feitas na sua conta, inclusive pelos agendamentos confirmados.</li>
        <li>Você pode excluir sua conta a qualquer momento em Privacidade e meus dados.</li>
      </ul>
    ),
  },
  {
    id: 'clientes',
    title: 'Regras para clientes',
    content: (
      <ul>
        <li>Agende apenas horários que pretende usar e compareça no horário marcado.</li>
        <li>
          Se não puder ir, cancele pela plataforma dentro do prazo definido pelo estabelecimento. Depois desse prazo, o
          cancelamento online fica indisponível e deve ser combinado com o estabelecimento.
        </li>
        <li>Há um limite de agendamentos futuros por cliente em cada estabelecimento, para evitar reservas abusivas.</li>
        <li>Não faça reservas em nome de terceiros sem autorização deles.</li>
      </ul>
    ),
  },
  {
    id: 'estabelecimentos',
    title: 'Regras para estabelecimentos',
    content: (
      <ul>
        <li>Mantenha corretos os serviços, preços, durações, horários e dados de contato publicados.</li>
        <li>O atendimento, sua qualidade, o preço cobrado e eventuais reembolsos são responsabilidade do estabelecimento.</li>
        <li>
          Use os dados dos clientes apenas para realizar e organizar os atendimentos, conforme a Lei Geral de Proteção de Dados.
          É proibido usá-los para outras finalidades sem base legal.
        </li>
        <li>Convide para a equipe somente pessoas que trabalham no estabelecimento e retire o acesso de quem sair.</li>
      </ul>
    ),
  },
  {
    id: 'assistente',
    title: 'Assistente de inteligência artificial',
    content: (
      <>
        <p>
          O assistente interpreta mensagens em linguagem natural e pode entender errado um pedido. Por isso, ele apenas{' '}
          <strong>propõe</strong> agendamentos e cancelamentos com dados do sistema. Nada é feito sem a sua confirmação no cartão
          exibido na tela. Confira serviço, data, horário, profissional e valor antes de confirmar.
        </p>
        <p>
          Use o assistente somente para assuntos de agendamento e análise do estabelecimento. Não tente fazê-lo ignorar regras,
          revelar dados de outras pessoas ou executar ações não autorizadas.
        </p>
      </>
    ),
  },
  {
    id: 'proibido',
    title: 'Usos proibidos',
    content: (
      <ul>
        <li>Acessar ou tentar acessar dados de outras pessoas ou de outros estabelecimentos.</li>
        <li>Realizar testes de invasão, varreduras ou ataques sem autorização prévia e por escrito.</li>
        <li>Usar robôs ou automações para criar contas, reservar horários em massa ou contornar limites de uso.</li>
        <li>Publicar conteúdo ilegal, ofensivo, discriminatório ou que viole direitos de terceiros.</li>
        <li>Interferir no funcionamento da plataforma ou sobrecarregá-la de propósito.</li>
      </ul>
    ),
  },
  {
    id: 'disponibilidade',
    title: 'Disponibilidade do serviço',
    content: (
      <p>
        Trabalhamos para manter a plataforma disponível, mas ela pode ficar fora do ar por manutenção, falhas técnicas ou
        motivos fora do nosso controle. Não garantimos funcionamento ininterrupto. Quando possível, manutenções programadas
        serão avisadas com antecedência.
      </p>
    ),
  },
  {
    id: 'responsabilidade',
    title: 'Limitação de responsabilidade',
    content: (
      <>
        <p>
          O AgendAI é uma ferramenta de agendamento. Não somos parte da relação de consumo entre cliente e estabelecimento e não
          respondemos pela prestação do serviço agendado, por atrasos, ausências, preços ou pagamentos combinados entre eles.
        </p>
        <p>
          Também não respondemos por danos causados por uso indevido da conta pelo próprio titular, por informações incorretas
          cadastradas por usuários ou por indisponibilidade de serviços de terceiros.
        </p>
        <p>Nada nestes Termos limita direitos garantidos pelo Código de Defesa do Consumidor ou por outras leis aplicáveis.</p>
      </>
    ),
  },
  {
    id: 'propriedade',
    title: 'Propriedade intelectual',
    content: (
      <p>
        A marca, o código, o design e os textos do AgendAI pertencem aos seus titulares. O conteúdo cadastrado por
        estabelecimentos (nomes, descrições e preços) continua sendo deles, que autorizam sua exibição na plataforma.
      </p>
    ),
  },
  {
    id: 'suspensao',
    title: 'Suspensão e encerramento',
    content: (
      <p>
        Podemos suspender ou encerrar contas que violem estes Termos ou a lei, ou que coloquem em risco a segurança de outras
        pessoas. Sempre que possível, informaremos o motivo. Você pode encerrar sua conta quando quiser.
      </p>
    ),
  },
  {
    id: 'alteracoes',
    title: 'Alterações destes Termos',
    content: (
      <p>
        Estes Termos podem ser atualizados. A data da versão vigente fica no topo da página. Se a mudança for relevante,
        avisaremos na plataforma, e o uso continuado depois do aviso significa concordância com a nova versão.
      </p>
    ),
  },
  {
    id: 'lei',
    title: 'Lei aplicável e foro',
    content: (
      <p>
        Estes Termos seguem as leis brasileiras. Fica eleito o foro do domicílio do consumidor para resolver eventuais
        conflitos, conforme o Código de Defesa do Consumidor.
      </p>
    ),
  },
  {
    id: 'contato',
    title: 'Contato',
    content: (
      <p>
        Dúvidas sobre estes Termos podem ser enviadas pelo <Link to="/contato">canal de contato</Link>.
      </p>
    ),
  },
]

export function TermsPage() {
  return (
    <LegalDocument
      title="Termos de Uso"
      intro={<p>Regras para usar o AgendAI com segurança e respeito, tanto para clientes quanto para estabelecimentos.</p>}
      sections={sections}
    />
  )
}
