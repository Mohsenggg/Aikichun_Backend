package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.roadmap.dto.PriorityTaskRequest;
import com.aikichun.domain.roadmap.dto.PriorityTaskResponse;
import com.aikichun.domain.roadmap.entity.PriorityTask;
import com.aikichun.domain.roadmap.repository.PriorityTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PriorityTaskService {

    private final PriorityTaskRepository priorityTaskRepository;

    @Transactional
    public PriorityTaskResponse createPriorityTask(PriorityTaskRequest request) {
        PriorityTask entity = PriorityTask.builder()
                .name(request.getName().trim())
                .color(request.getColor() != null ? request.getColor().trim() : null)
                .description(request.getDescription() != null ? request.getDescription().trim() : null)
                .build();

        PriorityTask saved = priorityTaskRepository.save(entity);
        return PriorityTaskResponse.fromEntity(saved);
    }

    @Transactional
    public PriorityTaskResponse updatePriorityTask(Long id, PriorityTaskRequest request) {
        PriorityTask entity = findPriorityTaskEntity(id);
        entity.setName(request.getName().trim());
        if (request.getColor() != null) {
            entity.setColor(request.getColor().trim());
        }
        if (request.getDescription() != null) {
            entity.setDescription(request.getDescription().trim().isEmpty() ? null : request.getDescription().trim());
        } else {
            entity.setDescription(null);
        }
        PriorityTask updated = priorityTaskRepository.save(entity);
        return PriorityTaskResponse.fromEntity(updated);
    }

    @Transactional(readOnly = true)
    public List<PriorityTaskResponse> getAllPriorityTasks() {
        return priorityTaskRepository.findAllByOrderByNameAsc().stream()
                .map(PriorityTaskResponse::fromEntity)
                .toList();
    }

    @Transactional
    public void deletePriorityTask(Long id) {
        PriorityTask entity = findPriorityTaskEntity(id);
        priorityTaskRepository.delete(entity);
    }

    public PriorityTask findPriorityTaskEntity(Long id) {
        return priorityTaskRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Priority Task not found with ID: " + id));
    }
}
