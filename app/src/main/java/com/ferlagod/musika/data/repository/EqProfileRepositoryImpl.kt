package com.ferlagod.musika.data.repository

import com.ferlagod.musika.data.local.db.dao.EqProfileDao
import com.ferlagod.musika.data.local.db.entity.EqProfileEntity
import com.ferlagod.musika.domain.model.EqProfile
import com.ferlagod.musika.domain.repository.EqProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EqProfileRepositoryImpl @Inject constructor(
    private val dao: EqProfileDao,
) : EqProfileRepository {

    override fun observeProfiles(): Flow<List<EqProfile>> = dao.observeAll().map { list ->
        list.map { e ->
            EqProfile(
                id = e.id,
                name = e.name,
                bandLevels = e.bandLevels.split(',').mapNotNull { it.trim().toIntOrNull() },
                bassBoost = e.bassBoost,
            )
        }
    }

    /** Guardar con un nombre que ya existe sobrescribe ese perfil. */
    override suspend fun save(name: String, bandLevels: List<Int>, bassBoost: Int): Long {
        val clean = name.trim()
        val existing = dao.idByName(clean)
        val entity = EqProfileEntity(
            id = existing ?: 0,
            name = clean,
            bandLevels = bandLevels.joinToString(","),
            bassBoost = bassBoost,
            createdAt = System.currentTimeMillis(),
        )
        val id = dao.upsert(entity)
        return existing ?: id
    }

    override suspend fun delete(id: Long) = dao.delete(id)
}
