package com.axiom.aicoach.data.local.dao

import androidx.room.*
import com.axiom.aicoach.data.local.entities.MealPlanEntity
import com.axiom.aicoach.data.local.entities.MealPlanItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MealPlanDao {
    @Query("SELECT * FROM meal_plans WHERE userId = :userId AND isActive = 1 LIMIT 1")
    fun getActiveMealPlan(userId: String): Flow<MealPlanEntity?>

    @Query("SELECT * FROM meal_plan_items WHERE planId = :planId ORDER BY mealType ASC")
    fun getItemsForPlan(planId: String): Flow<List<MealPlanItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: MealPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<MealPlanItemEntity>)

    @Query("UPDATE meal_plans SET isActive = 0 WHERE userId = :userId")
    suspend fun deactivateAll(userId: String)
}
