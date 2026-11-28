package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.ConflictException;
import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.LevelReorderRequest;
import com.aikichun.domain.roadmap.dto.LevelRequest;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.entity.Level;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.repository.LevelRepository;
import com.aikichun.domain.roadmap.repository.PhaseRepository;
import com.aikichun.domain.roadmap.repository.RoadmapRepository;
import com.aikichun.domain.roadmap.repository.SubtaskRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LevelService {

    private final LevelRepository levelRepository;
    private final RoadmapRepository roadmapRepository;
    private final PhaseRepository phaseRepository;
    private final TaskRepository taskRepository;
    private final SubtaskRepository subtaskRepository;
    private final TraineeCheckProgressRepository traineeCheckProgressRepository;
    private final TraineeTaskProgressRepository traineeTaskProgressRepository;

    @Transactional(readOnly = true)
    public List<LevelResponse> getAllLevels() {
        Roadmap roadmap = roadmapRepository.findFirstByIsActiveTrue().orElse(null);
        if (roadmap == null) {
            return Collections.emptyList();
        }
        List<Level> levels = levelRepository.findAllLevelsWithPhasesInRoadmap(roadmap.getId());
        if (levels.isEmpty()) {
            return Collections.emptyList();
        }
        List<Phase> allPhases = phaseRepository.findAllPhasesWithTasksInRoadmap(roadmap.getId());
        Map<Long, List<Phase>> phasesByLevelId = allPhases.stream()
                .collect(Collectors.groupingBy(p -> p.getLevel().getId()));

        return levels.stream()
                .map(level -> toSummaryResponse(level, phasesByLevelId.getOrDefault(level.getId(), Collections.emptyList())))
                .toList();
    }

    @Transactional
    public LevelResponse createLevel(LevelRequest request) {
        Roadmap roadmap = getActiveRoadmap();

        int position = (request.getPosition() != null && request.getPosition() > 0)
                ? request.getPosition()
                : levelRepository.findMaxPositionByRoadmapId(roadmap.getId()) + 1;

        BigDecimal weight = request.getWeight() != null ? request.getWeight() : BigDecimal.valueOf(10.00);
        if (weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Level weight must be greater than zero");
        }

        Level level = Level.builder()
                .roadmap(roadmap)
                .name(request.getName().trim())
                .description(normalizeOptionalString(request.getDescription()))
                .position(position)
                .link(normalizeOptionalString(request.getLink()))
                .weight(weight)
                .build();

        Level saved = levelRepository.save(level);
        return LevelResponse.fromEntity(saved);
    }

    @Transactional
    public LevelResponse updateLevel(Long id, LevelRequest request) {
        Level level = findLevelEntity(id);
        level.setName(request.getName().trim());
        if (request.getDescription() != null) {
            level.setDescription(normalizeOptionalString(request.getDescription()));
        }
        if (request.getPosition() != null && request.getPosition() > 0) {
            level.setPosition(request.getPosition());
        }
        if (request.getLink() != null) {
            level.setLink(normalizeOptionalString(request.getLink()));
        }
        if (request.getWeight() != null) {
            if (request.getWeight().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Level weight must be greater than zero");
            }
            level.setWeight(request.getWeight());
        }
        Level updated = levelRepository.save(level);
        List<Phase> phases = phaseRepository.findAllPhasesWithTasksInLevel(id);
        return toSummaryResponse(updated, phases);
    }

    @Transactional
    public LevelResponse updateLevelWeight(Long id, BigDecimal weight) {
        Level level = findLevelEntity(id);
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Level weight must be greater than zero");
        }
        level.setWeight(weight);
        Level updated = levelRepository.save(level);
        List<Phase> phases = phaseRepository.findAllPhasesWithTasksInLevel(id);
        return toSummaryResponse(updated, phases);
    }

    @Transactional
    public void deleteLevel(Long id) {
        Level level = findLevelEntity(id);

        List<Long> taskIds = taskRepository.findAllIdsByLevelId(id);
        List<Long> subtaskIds = subtaskRepository.findAllIdsByLevelId(id);

        boolean hasTaskProgress = !taskIds.isEmpty()
                && (traineeCheckProgressRepository.existsByTaskIdIn(taskIds)
                || traineeTaskProgressRepository.existsByTaskIdIn(taskIds));
        boolean hasSubtaskProgress = !subtaskIds.isEmpty()
                && (traineeCheckProgressRepository.existsBySubtaskIdIn(subtaskIds)
                || traineeTaskProgressRepository.existsBySubtaskIdIn(subtaskIds));

        if (hasTaskProgress || hasSubtaskProgress) {
            throw new ConflictException(
                    "Cannot delete level because its phases, tasks, or subtasks have existing trainee progress. Deactivate items instead.");
        }

        levelRepository.delete(level);
    }

    @Transactional
    public List<LevelResponse> reorderLevels(List<LevelReorderRequest> requests) {
        Roadmap roadmap = getActiveRoadmap();
        for (LevelReorderRequest req : requests) {
            Level level = levelRepository.findByIdAndRoadmapId(req.getId(), roadmap.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Level not found with ID: " + req.getId()));
            level.setPosition(req.getPosition());
            levelRepository.save(level);
        }

        List<Level> ordered = levelRepository.findByRoadmapIdOrderByPositionAsc(roadmap.getId());
        List<Phase> allPhases = phaseRepository.findAllPhasesWithTasksInRoadmap(roadmap.getId());
        Map<Long, List<Phase>> phasesByLevelId = allPhases.stream()
                .collect(Collectors.groupingBy(p -> p.getLevel().getId()));

        return ordered.stream()
                .map(l -> toSummaryResponse(l, phasesByLevelId.getOrDefault(l.getId(), Collections.emptyList())))
                .toList();
    }

    public Level findLevelEntity(Long id) {
        return levelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Level not found with ID: " + id));
    }

    private LevelResponse toSummaryResponse(Level level, List<Phase> phases) {
        int phasesCount = phases != null ? phases.size() : 0;
        int tasksCount = phases == null ? 0
                : phases.stream().mapToInt(p -> p.getTasks() != null ? p.getTasks().size() : 0).sum();
        return LevelResponse.fromEntity(level, Collections.emptyList(), phasesCount, tasksCount);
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

    private String normalizeOptionalString(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
