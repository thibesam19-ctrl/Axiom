package com.axiom.aicoach.ai.coaching

import com.axiom.aicoach.ai.provider.AiChatRequest
import com.axiom.aicoach.ai.provider.AiMessage
import com.axiom.aicoach.ai.provider.AiProviderFactory
import com.axiom.aicoach.ai.provider.AiProviderType
import com.axiom.aicoach.ai.provider.AiRole
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import javax.inject.Inject
import javax.inject.Singleton

@JsonClass(generateAdapter = true)
data class GeneratedWorkoutPlan(
    val name: String,
    val description: String,
    val daysPerWeek: Int,
    val workouts: List<GeneratedWorkout>
)

@JsonClass(generateAdapter = true)
data class GeneratedWorkout(
    val name: String,
    val dayOfWeek: Int,
    val estimatedDurationMin: Int,
    val exercises: List<GeneratedWorkoutExercise>
)

@JsonClass(generateAdapter = true)
data class GeneratedWorkoutExercise(
    val exerciseId: String,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val restSeconds: Int
)

@JsonClass(generateAdapter = true)
data class GeneratedMealPlan(
    val name: String,
    val targetCalories: Int,
    val meals: List<GeneratedMeal>
)

@JsonClass(generateAdapter = true)
data class GeneratedMeal(
    val type: String, // Breakfast, Lunch, Dinner, Snack
    val name: String,
    val description: String,
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int
)

@JsonClass(generateAdapter = true)
data class GeneratedPlans(
    val workoutPlan: GeneratedWorkoutPlan,
    val mealPlan: GeneratedMealPlan
)

@Singleton
class GenerationEngine @Inject constructor(
    private val aiProviderFactory: AiProviderFactory,
    private val moshi: Moshi
) {

    suspend fun generatePlans(
        goal: String,
        activityLevel: String,
        dietaryPreference: String,
        equipment: String,
        heightCm: Float,
        weightKg: Float,
        bodyFatEstimate: Float
    ): Result<GeneratedPlans> {
        val systemPrompt = """
            You are a world-class AI fitness and nutrition coach.
            Your task is to generate a highly customized Workout Plan and a Regional Meal Plan.
            
            The user profile:
            - Goal: ${"$"}{goal}
            - Activity Level: ${"$"}{activityLevel}
            - Dietary Preference (Region): ${"$"}{dietaryPreference}
            - Equipment: ${"$"}{equipment}
            - Height: ${"$"}{heightCm} cm
            - Weight: ${"$"}{weightKg} kg
            - Estimated Body Fat: ${"$"}{bodyFatEstimate}%
            
            Return ONLY a valid JSON object matching this structure exactly (no markdown, no extra text, strictly parsable JSON):
            {
              "workoutPlan": {
                "name": "string",
                "description": "string",
                "daysPerWeek": 4,
                "workouts": [
                  {
                    "name": "string",
                    "dayOfWeek": 1,
                    "estimatedDurationMin": 45,
                    "exercises": [
                      {
                        "exerciseId": "ex_bench_press",
                        "sets": 3,
                        "repsMin": 8,
                        "repsMax": 12,
                        "restSeconds": 90
                      }
                    ]
                  }
                ]
              },
              "mealPlan": {
                "name": "string",
                "targetCalories": 2000,
                "meals": [
                  {
                    "type": "Breakfast",
                    "name": "string",
                    "description": "string",
                    "calories": 400,
                    "proteinG": 30,
                    "carbsG": 40,
                    "fatG": 10
                  }
                ]
              }
            }
            
            Rules:
            1. Use ONLY these exact exercise IDs: ex_bench_press, ex_incline_db_press, ex_overhead_press, ex_lateral_raise, ex_squat, ex_romanian_dl, ex_pull_up, ex_barbell_row. Do NOT make up new exercise IDs.
            2. The Meal Plan MUST reflect the Regional Dietary Preference. For example, if Sri Lankan, include foods like dal, string hoppers, chicken curry. If Indian, paneer, roti, etc.
            3. The target calories and macros should align with the user's goal (e.g. surplus for muscle building, deficit for fat loss).
        """.trimIndent()

        val request = AiChatRequest(
            messages = listOf(AiMessage(AiRole.USER, "Generate my personalized workout and regional meal plan.")),
            systemPrompt = systemPrompt,
            maxTokens = 2500,
            temperature = 0.7f
        )

        val aiProvider = aiProviderFactory.getProvider(AiProviderType.LOCAL)
        val response = aiProvider.chat(request).getOrElse {
            return Result.failure(it)
        }
        
        val jsonString = response.content.trim().removePrefix("```json").removeSuffix("```").trim()

        return try {
            val adapter = moshi.adapter(GeneratedPlans::class.java)
            val plans = adapter.fromJson(jsonString)
                ?: throw IllegalStateException("Failed to parse AI response into GeneratedPlans")
            Result.success(plans)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
