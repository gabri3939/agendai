import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { assistantApi } from '@/api/endpoints'
import { CONTROLLER } from './legal'
import { LegalDocument, LegalTable, type LegalSection } from './LegalDocument'

/** Texto sobre o provedor de IA conforme a configuração real desta instalação. */
function AiProviderNotice() {
  const status = useQuery({ queryKey: ['assistant-status'], queryFn: assistantApi.status, staleTime: 5 * 60_000 })
  if (status.isPending) return <p>Verificando a configuração do assistente nesta instalação…</p>
  if (status.isError || !status.data) {
    return <p>Não foi possível verificar agora qual provedor de IA está em uso. Tente recarregar a página.</p>
  }
  const { configured, provider } = status.data
  if (!configured) {
    return <p><strong>Nesta instalação, o assistente de IA está desativado.</strong> Nenhuma mensagem é processada por modelos de linguagem.</p>
  }
  if (provider === 'ollama') {
    return (
      <p>
        <strong>Nesta instalação, o assistente usa um modelo de linguagem executado na própria infraestrutura do AgendAI.</strong>{' '}
        Suas mensagens não são enviadas a empresas de inteligência artificial.
      </p>
    )
  }
  if (provider === 'anthropic') {
    return (
      <p>
        <strong>Nesta instalação, o assistente usa a API da Anthropic PBC, empresa sediada nos Estados Unidos.</strong>{' '}
        As mensagens da conversa e os resultados das consultas necessárias para responder são enviados à Anthropic para gerar
        a resposta. Isso é uma transferência internacional de dados (LGPD, art. 33), feita para executar o serviço que você
        pediu. O tratamento pela Anthropic segue os termos e a política de privacidade dela.
      </p>
    )
  }
  return <p>Nesta instalação, o assistente usa o provedor “{provider}”.</p>
}

const sections: LegalSection[] = [
  {
    id: 'quem-somos',
    title: 'Quem somos e a quem esta política se aplica',
    content: (
      <>
        <p>
          O AgendAI é uma plataforma de agendamento online usada por estabelecimentos (barbearias, salões, clínicas e
          profissionais autônomos) e pelos clientes que agendam com eles. Esta política vale para o site e para a área logada
          do AgendAI.
        </p>
        <p>
          <strong>Controlador dos dados da sua conta:</strong> {CONTROLLER}. Para os dados de um agendamento, o
          estabelecimento escolhido por você também decide como usá-los no atendimento. Nesse caso, o AgendAI trata esses
          dados em nome do estabelecimento, para que a agenda funcione.
        </p>
      </>
    ),
  },
  {
    id: 'dados-coletados',
    title: 'Quais dados coletamos',
    content: (
      <>
        <p>Coletamos apenas o que é necessário para o funcionamento do serviço:</p>
        <LegalTable
          caption="Dados pessoais tratados pelo AgendAI"
          columns={['Categoria', 'Dados', 'Origem']}
          rows={[
            ['Conta', 'Nome, e-mail, celular (opcional), senha, data e versão do aceite destes documentos.', 'Você, no cadastro e no perfil.'],
            ['Agendamentos', 'Estabelecimento, serviço, profissional, data e horário, preço vigente na reserva, situação, observações que você escrever, cancelamentos e histórico de alterações.', 'Você e a equipe do estabelecimento.'],
            ['Conversas com o assistente', 'Mensagens enviadas, respostas e as consultas que o assistente fez para responder (serviços, horários, agendamentos).', 'Você, ao usar o chat.'],
            ['Equipe de estabelecimentos', 'Vínculo com o estabelecimento, papel (administrador ou profissional) e e-mail dos convites.', 'Administradores do estabelecimento.'],
            ['Segurança', 'Endereço IP e tipo de evento (login, falha de login, troca de senha, exclusão de conta), identificação do navegador das sessões ativas e contagem de tentativas de login.', 'Gerados automaticamente pelo uso.'],
            ['Contato', 'Nome, e-mail, assunto e mensagem.', 'Você, no formulário de contato.'],
          ]}
        />
        <p>
          A senha nunca é guardada como texto: armazenamos apenas um resumo criptográfico (Argon2id). Também não coletamos
          dados de pagamento, documentos como CPF, localização nem dados de navegação para publicidade.
        </p>
        <p>
          <strong>Evite escrever dados sensíveis</strong>, como informações de saúde, nas observações dos agendamentos ou no
          chat, a menos que sejam realmente necessários para o atendimento.
        </p>
      </>
    ),
  },
  {
    id: 'finalidades',
    title: 'Para que usamos os dados e com qual base legal',
    content: (
      <LegalTable
        caption="Finalidades e bases legais"
        columns={['Finalidade', 'Base legal (LGPD, art. 7)']}
        rows={[
          ['Criar e manter sua conta, autenticar o acesso e mostrar seus agendamentos.', 'Execução de contrato (inciso V).'],
          ['Fazer, remarcar e cancelar agendamentos e mostrá-los ao estabelecimento escolhido.', 'Execução de contrato (inciso V).'],
          ['Enviar e-mails do serviço: confirmação de cadastro, redefinição e troca de senha, convites de equipe e confirmação de exclusão da conta.', 'Execução de contrato (inciso V).'],
          ['Responder no chat do assistente de IA, quando você o utiliza.', 'Execução de contrato (inciso V).'],
          ['Proteger contas e o serviço: limites de tentativas, bloqueio temporário, detecção de uso indevido e registros de auditoria.', 'Legítimo interesse (inciso IX) e cumprimento de obrigação legal de guarda de registros de acesso, quando aplicável (inciso II e Marco Civil da Internet).'],
          ['Gerar indicadores para o estabelecimento (total de agendamentos, cancelamentos, ocupação), a partir da agenda dele.', 'Legítimo interesse do estabelecimento (inciso IX).'],
          ['Responder mensagens enviadas pelo canal de contato e atender pedidos do titular.', 'Exercício regular de direitos e cumprimento de obrigação legal (incisos II e VI).'],
        ]}
      />
    ),
  },
  {
    id: 'assistente',
    title: 'Assistente de inteligência artificial',
    content: (
      <>
        <p>
          O assistente ajuda a consultar serviços, horários e agendamentos por conversa. Ele não acessa o banco de dados
          diretamente: recebe apenas os resultados das consultas feitas pelo sistema, sempre limitadas à sua conta e ao
          estabelecimento em que você está.
        </p>
        <p>
          O assistente <strong>não toma decisões sozinho</strong>. Ele apenas propõe agendamentos e cancelamentos, e nada acontece
          sem a sua confirmação no cartão exibido na tela.
        </p>
        <AiProviderNotice />
        <p>As conversas ficam guardadas na sua conta para manter o contexto, até você excluir a conta.</p>
      </>
    ),
  },
  {
    id: 'compartilhamento',
    title: 'Com quem compartilhamos',
    content: (
      <>
        <ul>
          <li>
            <strong>Estabelecimento em que você agenda:</strong> vê seu nome, celular (se informado), serviço, horário,
            situação e observações dos agendamentos feitos com ele. Ele não vê seus agendamentos em outros estabelecimentos.
          </li>
          <li>
            <strong>Prestadores que operam o serviço:</strong> hospedagem da aplicação e do banco de dados, serviço de envio de
            e-mails e, quando configurado, o provedor de IA descrito acima.
          </li>
          <li>
            <strong>VLibras (Governo Federal):</strong> quando o tradutor de Libras está ativo, seu navegador carrega o widget a
            partir dos servidores do gov.br. Veja a <Link to="/cookies">Política de Cookies</Link>.
          </li>
          <li><strong>Autoridades públicas:</strong> somente quando houver obrigação legal ou ordem judicial.</li>
        </ul>
        <p>Não vendemos nem alugamos dados pessoais, e não os usamos para publicidade.</p>
      </>
    ),
  },
  {
    id: 'seguranca',
    title: 'Como protegemos os dados',
    content: (
      <>
        <ul>
          <li>Senhas armazenadas com Argon2id; links de recuperação de senha de uso único, válidos por 30 minutos.</li>
          <li>Sessão em cookies protegidos (HttpOnly e SameSite), conferida no servidor a cada acesso e encerrada no logout.</li>
          <li>Cada estabelecimento acessa apenas os próprios dados, com controle de permissões por papel.</li>
          <li>Limites de tentativas contra ataques de força bruta e envio abusivo de formulários.</li>
          <li>Acesso ao banco de dados com privilégios mínimos e registros de auditoria das ações sensíveis.</li>
        </ul>
        <p>
          Nenhum sistema é totalmente imune a falhas. Se ocorrer um incidente de segurança que possa causar risco ou dano
          relevante, comunicaremos a Autoridade Nacional de Proteção de Dados (ANPD) e as pessoas afetadas, como determina o
          art. 48 da LGPD.
        </p>
      </>
    ),
  },
  {
    id: 'retencao',
    title: 'Por quanto tempo guardamos',
    content: (
      <LegalTable
        caption="Prazos de retenção"
        columns={['Dado', 'Prazo']}
        rows={[
          ['Conta, conversas com o assistente e preferências', 'Enquanto a conta existir. Removidos na exclusão da conta.'],
          ['Sessões de acesso', 'Até 7 dias sem uso, renováveis até 30 dias. Registros vencidos são apagados diariamente.'],
          ['Links de confirmação e de recuperação de senha', 'Expiram em 24 horas e 30 minutos, respectivamente, e são apagados um dia depois.'],
          ['Agendamentos já realizados', 'Permanecem com o estabelecimento como registro do atendimento. Se você excluir a conta, ficam sem identificar você.'],
          ['Registros de segurança (IP e eventos)', 'Mantidos para segurança e para cumprir a guarda mínima de 6 meses prevista no Marco Civil da Internet. Nesta versão, não há exclusão automática desses registros, e eles não são usados para outra finalidade.'],
          ['Mensagens de contato', 'Mantidas para comprovar o atendimento do pedido.'],
        ]}
      />
    ),
  },
  {
    id: 'direitos',
    title: 'Seus direitos',
    content: (
      <>
        <p>Pela LGPD (art. 18), você pode pedir a qualquer momento:</p>
        <ul>
          <li>confirmação de que tratamos seus dados e acesso a eles;</li>
          <li>correção de dados incompletos, inexatos ou desatualizados;</li>
          <li>anonimização, bloqueio ou eliminação de dados desnecessários ou tratados em desconformidade;</li>
          <li>portabilidade dos dados;</li>
          <li>eliminação dos dados e informação sobre as consequências;</li>
          <li>informação sobre com quem compartilhamos seus dados;</li>
          <li>oposição a um tratamento e revisão de decisões automatizadas (art. 20).</li>
        </ul>
        <p>
          <strong>Como exercer:</strong> com a conta logada, acesse{' '}
          <Link to="/app/privacidade">Privacidade e meus dados</Link> para baixar uma cópia dos seus dados, corrigir seu perfil
          ou excluir a conta. Para os demais pedidos, use o <Link to="/contato?assunto=DIREITOS_TITULAR">canal de contato</Link>{' '}
          com o assunto “Direitos do titular”. Respondemos em até 15 dias, conforme o art. 19 da LGPD.
        </p>
        <p>
          Você também pode apresentar reclamação à ANPD pelo site{' '}
          <a href="https://www.gov.br/anpd" target="_blank" rel="noopener noreferrer">gov.br/anpd<span className="sr-only"> (abre em nova aba)</span></a>.
        </p>
      </>
    ),
  },
  {
    id: 'cookies',
    title: 'Cookies',
    content: (
      <p>
        Usamos apenas cookies essenciais para manter a sessão e proteger os formulários. Os detalhes e a opção de desativar o
        VLibras estão na <Link to="/cookies">Política de Cookies</Link>.
      </p>
    ),
  },
  {
    id: 'menores',
    title: 'Crianças e adolescentes',
    content: (
      <p>
        O AgendAI não é destinado a menores de 18 anos. Agendamentos para crianças e adolescentes devem ser feitos pela conta
        de um responsável legal.
      </p>
    ),
  },
  {
    id: 'encarregado',
    title: 'Encarregado e contato',
    content: (
      <p>
        Para falar sobre privacidade, inclusive com o encarregado pelo tratamento de dados pessoais, use o{' '}
        <Link to="/contato?assunto=PRIVACIDADE">canal de contato</Link> e escolha o assunto “Privacidade”.
      </p>
    ),
  },
  {
    id: 'alteracoes',
    title: 'Alterações nesta política',
    content: (
      <p>
        Quando esta política mudar, atualizaremos a data no topo da página. Mudanças relevantes serão informadas na plataforma
        antes de entrarem em vigor.
      </p>
    ),
  },
]

export function PrivacyPolicyPage() {
  return (
    <LegalDocument
      title="Política de Privacidade"
      intro={
        <p>
          Esta política explica, em linguagem direta, quais dados pessoais o AgendAI trata, para quê, com quem compartilha, por
          quanto tempo guarda e como você exerce seus direitos, de acordo com a Lei Geral de Proteção de Dados (Lei 13.709/2018).
        </p>
      }
      sections={sections}
    />
  )
}
