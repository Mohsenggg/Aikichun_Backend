package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.ConflictException;
import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.PhaseReorderRequest;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.repository.PhaseRepository;
import com.aikichun.domain.roadmap.repository.RoadmapRepository;
import com.aikichun.domain.roadmap.repository.SubtaskRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PhaseService {

    private final PhaseRepository phaseRepository;
    private final RoadmapRepository roadmapRepository;
    private final TaskRepository taskRepository;
    private final SubtaskRepository subtaskRepository;
    private final TraineeCheckProgressRepository traineeCheckProgressRepository;
    private final TraineeTaskProgressRepository traineeTaskProgressRepository;

    @Transactional
    public PhaseResponse createPhase(PhaseRequest request) {
        Roadmap roadmap = getActiveRoadmap();

        int position = (request.getPosition() != null && request.getPosition() > 0)
                ? request.getPosition()
                : phaseRepository.findMaxPositionByRoadmapId(roadmap.getId()) + 1;

        BigDecimal weight = request.getWeight() != null ? request.getWeight() : BigDecimal.valueOf(10.00);

        Phase phase = Phase.builder()
                .roadmap(roadmap)
                .name(request.getName().trim())
                .description(request.getDescription() != null && !request.getDescription().trim().isEmpty()
                        ? request.getDescription().trim() : null)
                .position(position)
                .link(request.getLink() != null && !request.getLink().trim().isEmpty()
                        ? request.getLink().trim() : null)
                .weight(weight)
                .build();

        Phase saved = phaseRepository.save(phase);
        return PhaseResponse.fromEntity(saved);
    }

    @Transactional
    public PhaseResponse updatePhase(Long id, PhaseRequest request) {
        Phase phase = findPhaseEntity(id);
        phase.setName(request.getName().trim());
        if (request.getDescription() != null) {
            phase.setDescription(request.getDescription().trim().isEmpty() ? null : request.getDescription().trim());
        }
        if (request.getPosition() != null && request.getPosition() > 0) {
            phase.setPosition(request.getPosition());
        }
        if (request.getLink() != null) {
            phase.setLink(request.getLink().trim().isEmpty() ? null : request.getLink().trim());
        }
        if (request.getWeight() != null) {
            phase.setWeight(request.getWeight());
        }
        Phase updated = phaseRepository.save(phase);
        return PhaseResponse.fromEntity(updated);
    }

    @Transactional
    public PhaseResponse updatePhaseWeight(Long id, BigDecimal weight) {
        Phase phase = findPhaseEntity(id);
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Phase weight must be greater than zero");
        }
        phase.setWeight(weight);
        Phase updated = phaseRepository.save(phase);
        return PhaseResponse.fromEntity(updated);
    }

    @Transactional
    public void deletePhase(Long id) {
        Phase phase = findPhaseEntity(id);

        List<Long> taskIds = taskRepository.findAllIdsByPhaseId(id);
        List<Long> subtaskIds = subtaskRepository.findAllIdsByPhaseId(id);

        boolean hasTaskProgress = !taskIds.isEmpty() && traineeCheckProgressRepository.existsByTaskIdIn(taskIds);
        boolean hasSubtaskProgress = !subtaskIds.isEmpty()
                && (traineeCheckProgressRepository.existsBySubtaskIdIn(subtaskIds)
                || traineeTaskProgressRepository.existsBySubtaskIdIn(subtaskIds));

        if (hasTaskProgress || hasSubtaskProgress) {
            throw new ConflictException(
                    "Cannot delete phase because its tasks or subtasks have existing trainee progress. Deactivate items instead.");
        }

        phaseRepository.delete(phase);
    }

    @Transactional
    public List<PhaseResponse> reorderPhases(List<PhaseReorderRequest> requests) {
        Roadmap roadmap = getActiveRoadmap();
        for (PhaseReorderRequest req : requests) {
            Phase phase = phaseRepository.findByIdAndRoadmapId(req.getId(), roadmap.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Phase not found with ID: " + req.getId()));
            phase.setPosition(req.getPosition());
            phaseRepository.save(phase);
        }

        return phaseRepository.findByRoadmapIdOrderByPositionAsc(roadmap.getId()).stream()
                .map(PhaseResponse::fromEntity)
                .toList();
    }

    public Phase findPhaseEntity(Long id) {
        return phaseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Phase not found with ID: " + id));
    }

    private Roadmap getActiveRoadmap() {
        return roadmapRepository.findFirstByIsActiveTrue()
                .orElseGet(() -> {
                    Roadmap newRoadmap = Roadmap.builder()
                            .name("Default Learning Roadmap")
                            .description("Core dynamic learning curriculum")
                            .isActive(true)
                            .build();
                    return roadmapRepository.save(newRoadmap);
                });
    }
}
