package com.axiom.aicoach.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.axiom.aicoach.ai.coaching.GenerationEngine
import com.axiom.aicoach.data.local.dao.MealPlanDao
import com.axiom.aicoach.data.local.dao.WorkoutDao
import com.axiom.aicoach.data.local.dao.WorkoutExerciseDao
import com.axiom.aicoach.data.local.dao.WorkoutPlanDao
import com.axiom.aicoach.data.local.entities.MealPlanEntity
import com.axiom.aicoach.data.local.entities.MealPlanItemEntity
import com.axiom.aicoach.data.local.entities.WorkoutEntity
import com.axiom.aicoach.data.local.entities.WorkoutExerciseEntity
import com.axiom.aicoach.data.local.entities.WorkoutPlanEntity
import com.axiom.aicoach.domain.model.ActivityLevel
import com.axiom.aicoach.domain.model.DietaryPreference
import com.axiom.aicoach.domain.model.Equipment
import com.axiom.aicoach.domain.model.ExperienceLevel
import com.axiom.aicoach.domain.model.FitnessGoal
import com.axiom.aicoach.domain.model.Sex
import com.axiom.aicoach.security.UserSession
import com.axiom.aicoach.util.newId
import com.axiom.aicoach.util.toDbString
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

data class OnboardingUiState(
    val selectedGoal: FitnessGoal? = null,
    val selectedSex: Sex? = null,
    val selectedActivity: ActivityLevel? = null,
    val selectedExperience: ExperienceLevel? = null,
    val selectedEquipment: Set<Equipment> = emptySet(),
    val selectedDiet: Set<DietaryPreference> = emptySet(),
    val heightCm: String = "170",
    val weightKg: String = "70",
    val isGenerating: Boolean = false,
    val generationComplete: Boolean = false,
    val generationError: String? = null
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val generationEngine: GenerationEngine,
    private val workoutPlanDao: WorkoutPlanDao,
    private val workoutDao: WorkoutDao,
    private val workoutExerciseDao: WorkoutExerciseDao,
    private val mealPlanDao: MealPlanDao,
    private val userSession: UserSession
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun updateGoal(goal: FitnessGoal) = _uiState.update { it.copy(selectedGoal = goal) }
    fun updateSex(sex: Sex) = _uiState.update { it.copy(selectedSex = sex) }
    fun updateActivity(activity: ActivityLevel) = _uiState.update { it.copy(selectedActivity = activity) }
    fun updateExperience(experience: ExperienceLevel) = _uiState.update { it.copy(selectedExperience = experience) }
    fun updateEquipment(equipment: Set<Equipment>) = _uiState.update { it.copy(selectedEquipment = equipment) }
    fun updateDiet(diet: Set<DietaryPreference>) = _uiState.update { it.copy(selectedDiet = diet) }
    fun updateHeight(height: String) = _uiState.update { it.copy(heightCm = height) }
    fun updateWeight(weight: String) = _uiState.update { it.copy(weightKg = weight) }

    fun generatePlansAndComplete() {
        val state = _uiState.value
        _uiState.update { it.copy(isGenerating = true, generationError = null) }

        viewModelScope.launch {
            val goal = state.selectedGoal?.name ?: "GENERAL_FITNESS"
            val activity = state.selectedActivity?.name ?: "MODERATE"
            val diet = state.selectedDiet.joinToString { it.name }
            val equipment = state.selectedEquipment.joinToString { it.name }
            val height = state.heightCm.toFloatOrNull() ?: 170f
            val weight = state.weightKg.toFloatOrNull() ?: 70f
            
            // Mock Body fat logic based on simple BMI ranges
            val bmi = weight / ((height / 100) * (height / 100))
            val estimatedBf = if (state.selectedSex == Sex.FEMALE) {
                (bmi * 1.2f) + 0.23f - 5.4f
            } else {
                (bmi * 1.2f) + 0.23f - 16.2f
            }.coerceIn(5f, 50f)

            val result = generationEngine.generatePlans(
                goal = goal,
                activityLevel = activity,
                dietaryPreference = diet.ifEmpty { "STANDARD" },
                equipment = equipment.ifEmpty { "NONE" },
                heightCm = height,
                weightKg = weight,
                bodyFatEstimate = estimatedBf
            )

            result.onSuccess { generated ->
                val userId = userSession.userId
                val now = LocalDateTime.now().toDbString()
                val planId = newId()
                
                // 1. Save Workout Plan
                val wp = WorkoutPlanEntity(
                    id = planId,
                    userId = userId,
                    name = generated.workoutPlan.name,
                    description = generated.workoutPlan.description,
                    goal = goal,
                    durationWeeks = 4,
                    daysPerWeek = generated.workoutPlan.daysPerWeek,
                    experienceLevel = state.selectedExperience?.name ?: "BEGINNER",
                    isActive = true,
                    createdAt = now
                )
                workoutPlanDao.upsert(wp)

                generated.workoutPlan.workouts.forEach { w ->
                    val workoutId = newId()
                    workoutDao.upsert(
                        WorkoutEntity(
                            id = workoutId,
                            planId = planId,
                            name = w.name,
                            dayOfWeek = w.dayOfWeek,
                            estimatedDurationMin = w.estimatedDurationMin
                        )
                    )
                    w.exercises.forEachIndexed { idx, ex ->
                        workoutExerciseDao.upsert(
                            WorkoutExerciseEntity(
                                id = newId(),
                                workoutId = workoutId,
                                exerciseId = ex.exerciseId,
                                sets = ex.sets,
                                repsMin = ex.repsMin,
                                repsMax = ex.repsMax,
                                restSeconds = ex.restSeconds,
                                notes = null,
                                order = idx
                            )
                        )
                    }
                }

                // 2. Save Meal Plan
                val mealPlanId = newId()
                val mp = MealPlanEntity(
                    id = mealPlanId,
                    userId = userId,
                    name = generated.mealPlan.name,
                    region = diet,
                    targetCalories = generated.mealPlan.targetCalories,
                    isActive = true,
                    createdAt = now
                )
                mealPlanDao.upsertPlan(mp)

                val mealItems = generated.mealPlan.meals.map { m ->
                    MealPlanItemEntity(
                        id = newId(),
                        planId = mealPlanId,
                        mealType = m.type,
                        name = m.name,
                        description = m.description,
                        calories = m.calories,
                        proteinG = m.proteinG,
                        carbsG = m.carbsG,
                        fatG = m.fatG
                    )
                }
                mealPlanDao.upsertItems(mealItems)

                _uiState.update { it.copy(isGenerating = false, generationComplete = true) }
            }.onFailure { err ->
                _uiState.update { it.copy(isGenerating = false, generationError = err.message) }
            }
        }
    }
}
