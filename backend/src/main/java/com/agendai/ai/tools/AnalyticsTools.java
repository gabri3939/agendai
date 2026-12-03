package com.agendai.ai.tools;

import com.agendai.ai.provider.LlmProvider.ToolCall;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.agendai.ai.provider.LlmProvider.ToolSpec;
import com.agendai.analytics.AnalyticsQueries;
import com.agendai.analytics.AnalyticsQueries.Period;
import com.agendai.common.error.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Ferramentas do assistente de ANÁLISE (somente administradores). Cada uma
 * executa uma consulta fixa de {@link AnalyticsQueries} para o negócio da
 * conversa. Não há ferramenta que aceite SQL ou nomes de tabela.
 */
@Component
public class AnalyticsTools implements ToolSet {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsTools.class);
    private static final Set<String> PERIOD = Set.of("data_inicial", "data_final");
    private static final String[] WEEKDAYS = {"", "segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo"};

    private final AnalyticsQueries queries;
    private final ObjectMapper mapper;
    private final List<ToolSpec> specs;

    public AnalyticsTools(AnalyticsQueries queries, ObjectMapper mapper) {
        this.queries = queries;
        this.mapper = mapper;
        this.specs = buildSpecs();
    }

    @Override
    public List<ToolSpec> specs() {
        return specs;
    }

    @Override
    public ToolResult execute(ToolCall call, Context ctx) {
        try {
            JsonNode out = switch (call.name()) {
                case "resumo_do_periodo" -> resumo(period(new ToolArgs(call.input(), PERIOD), ctx));
                case "servicos_por_procura" -> {
                    ToolArgs args = new ToolArgs(call.input(), Set.of("data_inicial", "data_final", "ordem", "limite"));
                    String ordem = args.optionalString("ordem", 10);
                    if (ordem != null && !Set.of("mais", "menos").contains(ordem)) {
                        throw new ToolArgs.ToolInputException("ordem deve ser 'mais' ou 'menos'.");
                    }
                    yield servicos(period(args, ctx), "menos".equals(ordem), args.optionalInt("limite", 10, 1, 50));
                }
                case "demanda_por_horario" -> demanda(period(new ToolArgs(call.input(), PERIOD), ctx));
                case "taxa_de_ocupacao" -> ocupacao(period(new ToolArgs(call.input(), PERIOD), ctx));
                default -> throw new ToolArgs.ToolInputException("Ferramenta desconhecida: " + call.name());
            };
            return new ToolResult(call.id(), write(out), false);
        } catch (ToolArgs.ToolInputException | ApiException e) {
            return new ToolResult(call.id(), write(mapper.createObjectNode().put("erro", e.getMessage())), true);
        } catch (RuntimeException e) {
            log.error("Falha na ferramenta de análise {}", call.name(), e);
            return new ToolResult(call.id(), write(mapper.createObjectNode().put("erro", "Falha interna ao consultar os dados.")), true);
        }
    }

    private Period period(ToolArgs args, Context ctx) {
        LocalDate from = args.requiredDate("data_inicial");
        LocalDate to = args.requiredDate("data_final");
        return queries.period(ctx.businessId(), from, to);
    }

    private JsonNode resumo(Period p) {
        AnalyticsQueries.Summary s = queries.summary(p);
        ObjectNode out = base(p, s.insufficientData());
        out.put("agendamentos_total", s.total());
        out.put("ativos_futuros_ou_pendentes", s.active());
        out.put("concluidos", s.completed());
        out.put("cancelados", s.cancelled());
        out.put("nao_compareceu", s.noShow());
        out.put("taxa_de_cancelamento", s.cancellationRate());
        out.put("faturamento_estimado", money(s.revenueCents()));
        out.put("faturamento_estimado_centavos", s.revenueCents());
        return out;
    }

    private JsonNode servicos(Period p, boolean ascending, int limit) {
        List<AnalyticsQueries.ServiceStat> stats = queries.servicesByDemand(p, ascending, limit);
        boolean empty = stats.stream().allMatch(x -> x.bookings() == 0);
        ObjectNode out = base(p, empty);
        out.put("ordem", ascending ? "menos procurados primeiro" : "mais procurados primeiro");
        ArrayNode list = out.putArray("servicos");
        stats.forEach(x -> list.addObject().put("servico", x.service()).put("agendamentos", x.bookings())
                .put("faturamento_estimado", money(x.revenueCents())));
        return out;
    }

    private JsonNode demanda(Period p) {
        List<AnalyticsQueries.Bucket> hours = queries.byHour(p);
        ObjectNode out = base(p, hours.isEmpty());
        ArrayNode h = out.putArray("por_hora_do_dia");
        hours.forEach(b -> h.addObject().put("hora", "%02d:00".formatted(b.key())).put("agendamentos", b.bookings()));
        ArrayNode d = out.putArray("por_dia_da_semana");
        queries.byWeekday(p).forEach(b -> d.addObject().put("dia", WEEKDAYS[b.key()]).put("agendamentos", b.bookings()));
        return out;
    }

    private JsonNode ocupacao(Period p) {
        AnalyticsQueries.Occupancy o = queries.occupancy(p);
        ObjectNode out = base(p, o.insufficientData());
        out.put("minutos_disponiveis", o.availableMinutes());
        out.put("minutos_reservados", o.bookedMinutes());
        out.put("taxa_de_ocupacao", o.rate());
        if (o.insufficientData()) {
            out.put("observacao", "Sem expediente cadastrado no período: não é possível calcular a ocupação.");
        }
        return out;
    }

    private ObjectNode base(Period p, boolean insufficient) {
        ObjectNode out = mapper.createObjectNode();
        out.put("periodo", p.from() + " a " + p.to());
        out.put("dados_insuficientes", insufficient);
        if (insufficient) {
            out.put("aviso", "Não há dados suficientes neste período. Não estime nem invente números.");
        }
        return out;
    }

    private static String money(long cents) {
        return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(cents / 100.0);
    }

    private String write(JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<ToolSpec> buildSpecs() {
        String period = "\"data_inicial\":{\"type\":\"string\",\"description\":\"AAAA-MM-DD (inclusive)\"},"
                + "\"data_final\":{\"type\":\"string\",\"description\":\"AAAA-MM-DD (inclusive); período máximo de 366 dias\"}";
        return List.of(
                spec("resumo_do_periodo",
                        "Totais de agendamentos no período: total, ativos, concluídos, cancelados, não comparecimentos, "
                                + "taxa de cancelamento e faturamento estimado.",
                        "{\"type\":\"object\",\"properties\":{" + period + "},\"required\":[\"data_inicial\",\"data_final\"]}"),
                spec("servicos_por_procura",
                        "Serviços ordenados por quantidade de agendamentos não cancelados no período (mais ou menos procurados).",
                        "{\"type\":\"object\",\"properties\":{" + period + ","
                                + "\"ordem\":{\"type\":\"string\",\"enum\":[\"mais\",\"menos\"]},"
                                + "\"limite\":{\"type\":\"integer\",\"description\":\"1 a 50 (padrão 10)\"}},"
                                + "\"required\":[\"data_inicial\",\"data_final\"]}"),
                spec("demanda_por_horario",
                        "Distribuição dos agendamentos não cancelados por hora do dia e por dia da semana (fuso do negócio).",
                        "{\"type\":\"object\",\"properties\":{" + period + "},\"required\":[\"data_inicial\",\"data_final\"]}"),
                spec("taxa_de_ocupacao",
                        "Taxa de ocupação: minutos reservados ÷ minutos disponíveis (funcionamento ∩ expediente, menos bloqueios).",
                        "{\"type\":\"object\",\"properties\":{" + period + "},\"required\":[\"data_inicial\",\"data_final\"]}"));
    }

    private ToolSpec spec(String name, String description, String schema) {
        try {
            return new ToolSpec(name, description, mapper.readTree(schema));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(name, e);
        }
    }
}
