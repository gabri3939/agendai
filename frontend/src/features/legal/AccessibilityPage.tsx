import { Link } from 'react-router-dom'
import { LegalDocument, LegalTable, type LegalSection } from './LegalDocument'

const sections: LegalSection[] = [
  {
    id: 'compromisso',
    title: 'Nosso compromisso',
    content: (
      <p>
        Queremos que qualquer pessoa consiga agendar e gerenciar atendimentos no AgendAI, inclusive quem usa leitor de tela,
        navega só pelo teclado, tem baixa visão ou se comunica em Libras. Usamos como referência as Diretrizes de
        Acessibilidade para Conteúdo Web (WCAG 2.2), nível AA, e a Lei Brasileira de Inclusão (Lei 13.146/2015).
      </p>
    ),
  },
  {
    id: 'recursos',
    title: 'Recursos disponíveis',
    content: (
      <LegalTable
        caption="Recursos de acessibilidade do AgendAI"
        columns={['Recurso', 'Como funciona']}
        rows={[
          ['Navegação por teclado', 'Todas as ações podem ser feitas com Tab, Shift+Tab, Enter, Espaço e setas. O foco fica sempre visível.'],
          ['Atalho “Pular para o conteúdo”', 'Primeiro item ao pressionar Tab em cada página, leva direto ao conteúdo principal.'],
          ['Leitores de tela', 'Estrutura com títulos, regiões e rótulos. Botões só com ícone têm nome acessível, e avisos e respostas do assistente são anunciados automaticamente.'],
          ['Contraste e temas', 'Cores com contraste adequado nos temas claro e escuro. O tema pode seguir a configuração do sistema.'],
          ['Gráficos', 'Os gráficos do painel podem ser exibidos como tabela, e os valores também aparecem em texto.'],
          ['Formulários', 'Cada campo tem rótulo, e os erros são descritos em texto e associados ao campo.'],
          ['Zoom e telas pequenas', 'O layout se adapta ao celular e ao zoom de até 200% sem rolagem lateral. Os alvos de toque respeitam o mínimo da WCAG 2.2, e os principais botões e campos têm 44 pixels de altura.'],
          ['Movimento reduzido', 'Animações são desligadas quando o sistema pede menos movimento.'],
          ['VLibras', 'Tradutor de Português para Libras do Governo Federal, no lado direito da tela. Pode ser desativado na Política de Cookies.'],
        ]}
      />
    ),
  },
  {
    id: 'vlibras',
    title: 'Como usar o VLibras',
    content: (
      <ul>
        <li>Ative o botão com o símbolo de mãos na lateral direita da tela.</li>
        <li>Selecione ou clique em um texto da página para que o avatar traduza para Libras.</li>
        <li>No painel do VLibras é possível ajustar a velocidade, a legenda e a região do sinal.</li>
      </ul>
    ),
  },
  {
    id: 'limitacoes',
    title: 'Limitações conhecidas',
    content: (
      <ul>
        <li>
          O VLibras é um serviço externo. Se o site do gov.br estiver indisponível ou bloqueado na sua rede, o botão não aparece.
        </li>
        <li>As respostas do assistente de IA são texto gerado automaticamente e podem não ter a mesma clareza do restante do site.</li>
        <li>Ainda não fizemos testes com pessoas usuárias de tecnologias assistivas. A verificação atual é automatizada e manual.</li>
      </ul>
    ),
  },
  {
    id: 'relatar',
    title: 'Encontrou uma barreira?',
    content: (
      <p>
        Conte para nós pelo <Link to="/contato?assunto=SUPORTE">canal de contato</Link>. Informe a página, o que tentou fazer e,
        se puder, o navegador e a tecnologia assistiva usados. Vamos analisar e responder.
      </p>
    ),
  },
]

export function AccessibilityPage() {
  return (
    <LegalDocument
      title="Acessibilidade"
      intro={<p>Recursos de acessibilidade do AgendAI, limitações conhecidas e como relatar dificuldades.</p>}
      sections={sections}
    />
  )
}
