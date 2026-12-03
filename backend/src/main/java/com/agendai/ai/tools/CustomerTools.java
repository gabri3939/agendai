package com.agendai.ai.tools;

import com.agendai.ai.AiProperties;
import com.agendai.ai.conversation.PendingActionStore;
import com.agendai.ai.conversation.PendingActionStore.PendingAction;
import com.agendai.ai.provider.LlmProvider.ToolCall;
import com.agendai.ai.provider.LlmProvider.ToolResult;
import com.agendai.ai.provider.LlmProvider.ToolSpec;
import com.agendai.business.Business;
import com.agendai.business.BusinessRepository;
import com.agendai.business.access.BusinessAccess;
import com.agendai.catalog.PublicCatalogService;
import com.agendai.common.error.ApiException;
import com.agendai.scheduling.Appointment;
import com.agendai.scheduling.AppointmentRepository;
import com.agendai.scheduling.AppointmentViews;
import com.agendai.scheduling.availability.AvailabilityService;
import com.agendai.scheduling.availability.AvailabilityService.Slot;
import com.agendai.scheduling.dto.SchedulingDtos.AppointmentView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Ferramentas do assistente de agendamento (cliente).
 *
 * Regras de segurança:
 *  - leitura de dados SEMPRE pelos serviços do domínio (o modelo nunca acessa o banco);
 *  - identidade e negócio vêm do contexto do servidor, nunca dos argumentos;
 *  - criar_agendamento e cancelar_agendamento NÃO executam nada: registram uma
 *    proposta que só o próprio cliente pode confirmar na interface;
 *  - todo erro volta ao modelo como mensagem segura (sem detalhes internos).
 */
@Component
public class CustomerTools implements ToolSet {

    private static final Logger log = LoggerFactory.getLogger(CustomerTools.class);
    static final int MAX_SLOTS_RETURNED = 16;
    static final int MAX_DAYS_AHEAD = 90;

    private final BusinessRepository businesses;
    private final PublicCatalogService catalog;
    private final AvailabilityService availability;
    private final AppointmentRepository appointments;
    private final AppointmentViews views;
    private final PendingActionStore actions;
    private final AiProperties props;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final List<ToolSpec> specs;

    public CustomerTools(BusinessRepository businesses, PublicCatalogService catalog, AvailabilityService availability,
                         AppointmentRepository appointments, AppointmentViews views, PendingActionStore actions,
                         AiProperties props, ObjectMapper mapper, Clock clock) {
        this.businesses = businesses;
        this.catalog = catalog;
        this.availability = availability;
        this.appointments = appointments;
        this.views = views;
        this.actions = actions;
        this.props = props;
        this.mapper = mapper;
        this.clock = clock;
        this.specs = buildSpecs();
    }

    @Override
    public List<ToolSpec> specs() {
        return specs;
    }

    @Override
    public ToolResult execute(ToolCall call, Context ctx) {
        try {
            JsonNode result = switch (call.name()) {
                case "consultar_servicos" -> consultarServicos(new ToolArgs(call.input(), Set.of()), ctx);
                case "consultar_disponibilidade" -> consultarDisponibilidade(new ToolArgs(call.input(),
                        Set.of("servico_id", "data", "profissional_id", "a_partir_de", "ate")), ctx);
                case "consultar_agendamentos_do_usuario" -> consultarAgendamentos(new ToolArgs(call.input(), Set.of()), ctx);
                case "criar_agendamento" -> criarAgendamento(new ToolArgs(call.input(),
                        Set.of("servico_id", "inicio", "profissional_id", "observacoes")), ctx);
                case "cancelar_agendamento" -> cancelarAgendamento(new ToolArgs(call.input(), Set.of("agendamento_id")), ctx);
                default -> throw new ToolArgs.ToolInputException("Ferramenta desconhecida: " + call.name());
            };
            return new ToolResult(call.id(), write(result), false);
        } catch (ToolArgs.ToolInputException e) {
            return error(call, e.getMessage());
        } catch (ApiException e) {
            // Mensagens de domínio já são seguras para exibição (ex.: "Serviço não encontrado.").
            return error(call, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Falha inesperada na ferramenta {}", call.name(), e);
            return error(call, "Falha interna ao executar a ferramenta. Tente novamente ou peça ao cliente para usar a página de agendamento.");
        }
    }

    // --------------------------------------------------------------- consultas

    private JsonNode consultarServicos(ToolArgs args, Context ctx) {
        Business b = business(ctx);
        PublicCatalogService.BusinessDetail detail = catalog.bySlug(b.getSlug());
        Map<UUID, String> proNames = new java.util.HashMap<>();
        detail.professionals().forEach(p -> proNames.put(p.id(), p.name()));
        ObjectNode out = mapper.createObjectNode();
        out.put("negocio", detail.name());
        ArrayNode list = out.putArray("servicos");
        for (PublicCatalogService.ServiceCard s : detail.services()) {
            ObjectNode n = list.addObject();
            n.put("id", s.id().toString());
            n.put("nome", s.name());
            if (s.description() != null) {
                n.put("descricao", s.description());
            }
            n.put("preco", money(s.priceCents()));
            n.put("duracao_minutos", s.durationMinutes());
            ArrayNode pros = n.putArray("profissionais");
            s.professionalIds().forEach(id -> pros.addObject().put("id", id.toString()).put("nome", proNames.get(id)));
        }
        if (detail.services().isEmpty()) {
            out.put("observacao", "Este negócio não tem serviços disponíveis para agendamento no momento.");
        }
        return out;
    }

    private JsonNode consultarDisponibilidade(ToolArgs args, Context ctx) {
        UUID serviceId = args.requiredUuid("servico_id");
        LocalDate date = args.requiredDate("data");
        UUID proId = args.optionalUuid("profissional_id");
        LocalTime from = args.optionalTime("a_partir_de");
        LocalTime to = args.optionalTime("ate");
        LocalDate today = LocalDate.now(clock.withZone(ctx.zone()));
        if (date.isBefore(today)) {
            throw new ToolArgs.ToolInputException("A data " + date + " já passou. Hoje é " + today + ".");
        }
        if (date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new ToolArgs.ToolInputException("Consulte datas até " + MAX_DAYS_AHEAD + " dias à frente.");
        }

        List<Slot> slots = availability.forDay(ctx.businessId(), serviceId, proId, date).slots().stream()
                .filter(s -> from == null || !s.startsAt().toLocalTime().isBefore(from))
                .filter(s -> to == null || !s.startsAt().toLocalTime().isAfter(to))
                .toList();

        ObjectNode out = mapper.createObjectNode();
        out.put("data", date.toString());
        out.put("servico_id", serviceId.toString());
        ArrayNode list = out.putArray("horarios_livres");
        slots.stream().limit(MAX_SLOTS_RETURNED).forEach(s -> list.add(slotNode(s)));
        if (slots.size() > MAX_SLOTS_RETURNED) {
            out.put("observacao", "Há mais " + (slots.size() - MAX_SLOTS_RETURNED) + " horários; refine com a_partir_de/ate.");
        }
        if (slots.isEmpty()) {
            ArrayNode next = out.putArray("proximos_horarios_livres");
            availability.nextAvailable(ctx.businessId(), serviceId, proId, date.plusDays(1), 5)
                    .forEach(s -> next.add(slotNode(s)));
            out.put("observacao", next.isEmpty()
                    ? "Não há horários livres nos próximos dias para este filtro."
                    : "Sem horários na data/janela pedida. Ofereça os próximos horários livres listados.");
            ctx.rememberSlots(serviceId, next);
        } else {
            ctx.rememberSlots(serviceId, list);
        }
        return out;
    }

    private JsonNode consultarAgendamentos(ToolArgs args, Context ctx) {
        List<Appointment> mine = appointments.findUpcomingOfCustomer(ctx.user().id(), Instant.now(clock), PageRequest.of(0, 20))
                .getContent().stream()
                .filter(a -> a.getBusinessId().equals(ctx.businessId()))
                .filter(a -> a.getStatus().isActive())
                .toList();
        ObjectNode out = mapper.createObjectNode();
        ArrayNode list = out.putArray("agendamentos");
        for (AppointmentView v : views.of(mine)) {
            list.addObject()
                    .put("id", v.id().toString())
                    .put("servico", v.service().name())
                    .put("profissional", v.professional().name())
                    .put("inicio", v.startsAt().toString())
                    .put("status", v.status())
                    .put("pode_cancelar_online", v.cancellable());
        }
        if (list.isEmpty()) {
            out.put("observacao", "O cliente não tem agendamentos futuros neste negócio.");
        }
        return out;
    }

    // ------------------------------------------------- propostas (confirmação)

    private JsonNode criarAgendamento(ToolArgs args, Context ctx) {
        UUID serviceId = args.requiredUuid("servico_id");
        OffsetDateTime start = args.requiredDateTime("inicio");
        UUID proId = args.optionalUuid("profissional_id");
        String notes = args.optionalString("observacoes", 300);

        // Revalida AGORA com os dados reais (a confirmação revalidará de novo).
        LocalDate date = start.atZoneSameInstant(ctx.zone()).toLocalDate();
        Slot slot = availability.forDay(ctx.businessId(), serviceId, proId, date).slots().stream()
                .filter(s -> s.startsAt().toInstant().equals(start.toInstant()))
                .findFirst()
                .orElseThrow(() -> new ToolArgs.ToolInputException(
                        "Este horário não está disponível. Consulte a disponibilidade e ofereça horários livres reais."));

        AvailabilityService.BookingContext bc = availability.context(ctx.businessId(), serviceId);
        ObjectNode payload = mapper.createObjectNode();
        payload.put("businessId", ctx.businessId().toString());
        payload.put("serviceId", serviceId.toString());
        payload.put("startsAt", slot.startsAt().toString());
        if (proId != null) {
            payload.put("professionalId", proId.toString());
        }
        if (notes != null && !notes.isBlank()) {
            payload.put("notes", notes.strip());
        }
        // Resumo exibido ao cliente: montado pelo servidor, nunca pelo modelo.
        ObjectNode summary = payload.putObject("summary");
        summary.put("businessName", bc.business().getName());
        summary.put("serviceName", bc.service().getName());
        summary.put("priceCents", bc.service().getPriceCents());
        summary.put("durationMinutes", bc.service().getDurationMinutes());
        summary.put("startsAt", slot.startsAt().toString());
        summary.put("professionalName", proId != null
                ? slot.professionals().stream().filter(p -> p.id().equals(proId)).map(AvailabilityService.ProfessionalRef::name).findFirst().orElse("Não informado")
                : slot.professionals().size() == 1 ? slot.professionals().getFirst().name() : "Primeiro profissional disponível");

        PendingAction action = actions.create(ctx.conversationId(), ctx.user().id(), ctx.businessId(),
                PendingActionStore.Type.CREATE_APPOINTMENT, payload, Instant.now(clock).plus(props.pendingActionTtl()));
        ctx.createdActions().add(action);

        ObjectNode out = mapper.createObjectNode();
        out.put("status", "AGUARDANDO_CONFIRMACAO_DO_CLIENTE");
        out.put("acao_id", action.id().toString());
        out.set("resumo", summary.deepCopy().put("preco", money(bc.service().getPriceCents())));
        out.put("instrucao", "NADA foi agendado ainda. Peça ao cliente que confira os dados e toque em "
                + "\"Confirmar\" no cartão exibido. Não diga que está agendado.");
        return out;
    }

    private JsonNode cancelarAgendamento(ToolArgs args, Context ctx) {
        UUID appointmentId = args.requiredUuid("agendamento_id");
        Appointment a = appointments.findById(appointmentId)
                // Só agendamentos do PRÓPRIO cliente, neste negócio.
                .filter(x -> x.getCustomerId().equals(ctx.user().id()) && x.getBusinessId().equals(ctx.businessId()))
                .orElseThrow(() -> new ToolArgs.ToolInputException("Agendamento não encontrado entre os agendamentos do cliente."));
        AppointmentView v = views.of(a);
        if (!v.cancellable()) {
            throw new ToolArgs.ToolInputException(a.getStatus().isActive()
                    ? "O prazo para cancelar online terminou. Oriente o cliente a falar com o estabelecimento."
                    : "Este agendamento não está ativo.");
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.put("appointmentId", appointmentId.toString());
        ObjectNode summary = payload.putObject("summary");
        summary.put("businessName", v.business().name());
        summary.put("serviceName", v.service().name());
        summary.put("professionalName", v.professional().name());
        summary.put("startsAt", v.startsAt().toString());
        summary.put("priceCents", v.priceCents());
        summary.put("durationMinutes", v.durationMinutes());

        PendingAction action = actions.create(ctx.conversationId(), ctx.user().id(), ctx.businessId(),
                PendingActionStore.Type.CANCEL_APPOINTMENT, payload, Instant.now(clock).plus(props.pendingActionTtl()));
        ctx.createdActions().add(action);

        ObjectNode out = mapper.createObjectNode();
        out.put("status", "AGUARDANDO_CONFIRMACAO_DO_CLIENTE");
        out.put("acao_id", action.id().toString());
        out.set("resumo", summary.deepCopy());
        out.put("instrucao", "NADA foi cancelado ainda. Peça ao cliente que toque em \"Confirmar cancelamento\" no cartão exibido.");
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private Business business(Context ctx) {
        return businesses.findById(ctx.businessId()).orElseThrow(BusinessAccess::notFound);
    }

    private ObjectNode slotNode(Slot s) {
        ObjectNode n = mapper.createObjectNode();
        n.put("inicio", s.startsAt().toString());
        n.put("hora_local", s.startsAt().toLocalTime().toString());
        ArrayNode pros = n.putArray("profissionais");
        s.professionals().forEach(p -> pros.addObject().put("id", p.id().toString()).put("nome", p.name()));
        return n;
    }

    private static String money(int cents) {
        return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(cents / 100.0);
    }

    private ToolResult error(ToolCall call, String message) {
        return new ToolResult(call.id(), write(mapper.createObjectNode().put("erro", message)), true);
    }

    private String write(JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ definições

    private List<ToolSpec> buildSpecs() {
        return List.of(
                spec("consultar_servicos",
                        "Lista os serviços ATIVOS deste negócio com id, preço, duração e os profissionais que os realizam. "
                                + "Use antes de falar de qualquer serviço, preço ou profissional.",
                        """
                        {"type":"object","properties":{},"required":[]}"""),
                spec("consultar_disponibilidade",
                        "Retorna os horários LIVRES reais de um serviço em uma data (fuso do negócio). Sem profissional_id, "
                                + "considera todos os profissionais aptos. Use a_partir_de/ate (HH:MM) para pedidos como "
                                + "'depois das 15h' ou 'fim da tarde'. Se a data não tiver horários, retorna os próximos livres.",
                        """
                        {"type":"object","properties":{
                          "servico_id":{"type":"string","description":"id do serviço (de consultar_servicos)"},
                          "data":{"type":"string","description":"data no formato AAAA-MM-DD"},
                          "profissional_id":{"type":"string","description":"opcional: id do profissional desejado"},
                          "a_partir_de":{"type":"string","description":"opcional: hora mínima HH:MM"},
                          "ate":{"type":"string","description":"opcional: hora máxima de início HH:MM"}
                        },"required":["servico_id","data"]}"""),
                spec("consultar_agendamentos_do_usuario",
                        "Lista os agendamentos futuros ativos do cliente atual neste negócio (id, serviço, profissional, "
                                + "início e se ainda pode cancelar online).",
                        """
                        {"type":"object","properties":{},"required":[]}"""),
                spec("criar_agendamento",
                        "PROPÕE um agendamento para o cliente confirmar. Não agenda nada: o servidor revalida o horário e "
                                + "mostra um cartão de confirmação ao cliente. Use apenas um 'inicio' exatamente como retornado "
                                + "por consultar_disponibilidade. Se o cliente mudar serviço, horário ou profissional, chame de novo.",
                        """
                        {"type":"object","properties":{
                          "servico_id":{"type":"string","description":"id do serviço"},
                          "inicio":{"type":"string","description":"início ISO-8601 com fuso, copiado de consultar_disponibilidade"},
                          "profissional_id":{"type":"string","description":"opcional: id do profissional escolhido pelo cliente"},
                          "observacoes":{"type":"string","description":"opcional: observação do cliente (até 300 caracteres)"}
                        },"required":["servico_id","inicio"]}"""),
                spec("cancelar_agendamento",
                        "PROPÕE o cancelamento de um agendamento do próprio cliente (id de consultar_agendamentos_do_usuario). "
                                + "Não cancela nada: o cliente precisa confirmar no cartão exibido.",
                        """
                        {"type":"object","properties":{
                          "agendamento_id":{"type":"string","description":"id do agendamento"}
                        },"required":["agendamento_id"]}"""));
    }

    private ToolSpec spec(String name, String description, String schema) {
        try {
            return new ToolSpec(name, description, mapper.readTree(schema));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
