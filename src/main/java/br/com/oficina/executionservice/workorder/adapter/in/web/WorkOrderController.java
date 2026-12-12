package br.com.oficina.executionservice.workorder.adapter.in.web;

import br.com.oficina.executionservice.workorder.application.port.in.WorkOrderUseCase;
import br.com.oficina.executionservice.workorder.domain.WorkOrderStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Ordens de serviço (mecânico)",
        description = "Fila do mecânico, diagnóstico e execução. Cada ação responde ao orquestrador da saga no OS Service")
@RestController
@RequestMapping("/api/work-orders")
public class WorkOrderController {
    private final WorkOrderUseCase workOrders;

    public WorkOrderController(WorkOrderUseCase workOrders) {
        this.workOrders = workOrders;
    }

    @GetMapping
    @Operation(summary = "Fila por status (padrão: aguardando diagnóstico), da mais antiga para a mais nova")
    public List<WorkOrderResponseDto> list(@RequestParam(required = false) WorkOrderStatus status) {
        return workOrders.list(status).stream().map(WorkOrderResponseDto::from).toList();
    }

    @GetMapping("/{osId}")
    public WorkOrderResponseDto get(@PathVariable Long osId) {
        return WorkOrderResponseDto.from(workOrders.get(osId));
    }

    @PostMapping("/{osId}/diagnosis/start")
    @Operation(summary = "Pega a OS para diagnóstico (envia DiagnosticoIniciado)")
    public WorkOrderResponseDto startDiagnosis(@PathVariable Long osId, Authentication user) {
        return WorkOrderResponseDto.from(workOrders.startDiagnosis(osId, user.getName()));
    }

    @PostMapping("/{osId}/diagnosis")
    @Operation(summary = "Registra o diagnóstico com itens do catálogo (envia DiagnosticoConcluido com os preços)")
    public WorkOrderResponseDto concludeDiagnosis(@PathVariable Long osId,
                                                  @RequestBody @Valid WorkOrderRequestDtos.DiagnosisDto request,
                                                  Authentication user) {
        return WorkOrderResponseDto.from(workOrders.concludeDiagnosis(osId, request.diagnosis(), request.toItems(),
                user.getName()));
    }

    @PostMapping("/{osId}/finish")
    @Operation(summary = "Finaliza a execução (envia ExecucaoFinalizada)")
    public WorkOrderResponseDto finish(@PathVariable Long osId, Authentication user) {
        return WorkOrderResponseDto.from(workOrders.finish(osId, user.getName()));
    }

    @PostMapping("/{osId}/failure")
    @Operation(summary = "Registra falha na execução (envia ExecucaoFalhou ERRO_EXECUCAO; as peças voltam na compensação)")
    public WorkOrderResponseDto fail(@PathVariable Long osId, @RequestBody @Valid WorkOrderRequestDtos.FailureDto request,
                                     Authentication user) {
        return WorkOrderResponseDto.from(workOrders.fail(osId, request.detail(), user.getName()));
    }
}
