package dev.bonygod.listacompra.login.data.datasource

import dev.bonygod.listacompra.getPlatform
import dev.bonygod.listacompra.login.data.model.NotificationsReponse
import dev.bonygod.listacompra.login.data.model.UserResponse
import dev.bonygod.listacompra.login.domain.mapper.toDomain
import dev.bonygod.listacompra.login.domain.model.ContadoresResena
import dev.bonygod.listacompra.login.domain.model.Notifications
import dev.bonygod.listacompra.mislistas.domain.model.AlexaConfig
import dev.bonygod.listacompra.mislistas.domain.model.ListaInfo
import dev.gitlive.firebase.auth.EmailAuthProvider
import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.auth.FirebaseUser
import dev.gitlive.firebase.firestore.FieldPath
import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import dev.gitlive.firebase.firestore.FirebaseFirestore
import dev.gitlive.firebase.firestore.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

class UsersDataSource(
    private val auth: FirebaseAuth,
    private val firebase: FirebaseFirestore
) {
    private suspend fun createUserDocument(
        uid: String,
        nombre: String,
        email: String,
        merge: Boolean = false
    ): String {
        val newLista = createNewListaCompra()
        firebase.collection("usuarios")
            .document(uid)
            .set(
                data = mapOf(
                    "nombre" to nombre,
                    "email" to email,
                    "apiKey" to "",
                    "listas" to listOf(newLista)
                ),
                merge = merge
            )
        return newLista
    }

    /**
     * Registrar un nuevo usuario con email y contraseña e incluirlo en la tabla usuarios
     */
    suspend fun userRegister(email: String, password: String): UserResponse {
        val result = auth.createUserWithEmailAndPassword(email, password)
        val nombre = result.user?.email?.substringBefore("@").orEmpty()
        val userEmail = result.user?.email.orEmpty()
        createUserDocument(result.user?.uid.orEmpty(), nombre, userEmail)
        return UserResponse(
            uid = result.user?.uid.orEmpty(),
            nombre = nombre,
            email = userEmail,
            apiKey = "",
            listas = listOf()
        )
    }

    suspend fun userGoogleRegister(uid: String, displayName: String, email: String): UserResponse {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios")
            .document(userUID)
            .get()
        if (userDoc.exists) {
            return UserResponse(
                uid = userUID,
                nombre = userDoc.get("nombre") as? String ?: "",
                email = userDoc.get("email") as? String ?: "",
                apiKey = "",
                listas = userDoc.get("listas") as List<String>,
                listaAlexa = userDoc.get("listaAlexa") as? String ?: "",
                alexaVinculada = userDoc.get("alexaVinculada") as? Boolean ?: false
            )
        }
        val newLista = createUserDocument(uid, displayName, email)
        return UserResponse(
            uid = uid,
            nombre = displayName,
            email = email,
            apiKey = "",
            listas = listOf(newLista)
        )
    }

    suspend fun hasActiveSession(): Boolean {
        val restoredUser = withTimeoutOrNull(3.seconds) {
            auth.authStateChanged.first()
        }
        return (restoredUser ?: auth.currentUser) != null
    }

    fun isAnonymous(): Boolean = auth.currentUser?.isAnonymous == true

    suspend fun signInAnonymously(): UserResponse {
        val result = auth.signInAnonymously()
        val uid = result.user?.uid.orEmpty()
        val newLista = createUserDocument(uid, "", "")
        return UserResponse(
            uid = uid,
            nombre = "",
            email = "",
            apiKey = "",
            listas = listOf(newLista)
        )
    }

    suspend fun repairUserDocument(uid: String, nombre: String, email: String): UserResponse {
        val newLista = createUserDocument(uid, nombre, email, merge = true)
        return UserResponse(
            uid = uid,
            nombre = nombre,
            email = email,
            apiKey = "",
            listas = listOf(newLista)
        )
    }

    suspend fun updateNombre(nombre: String) {
        val uid = auth.currentUser?.uid.orEmpty()
        firebase.collection("usuarios")
            .document(uid)
            .set(
                data = mapOf("nombre" to nombre),
                merge = true
            )
        try {
            auth.currentUser?.updateProfile(displayName = nombre)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private suspend fun updateUserProfile(uid: String, nombre: String, email: String) {
        firebase.collection("usuarios")
            .document(uid)
            .set(
                data = mapOf(
                    "nombre" to nombre,
                    "email" to email
                ),
                merge = true
            )
    }

    suspend fun linkWithEmail(email: String, password: String): UserResponse {
        val currentUser = auth.currentUser
            ?: throw IllegalStateException("No hay una sesión activa que vincular.")
        val credential = EmailAuthProvider.credential(email, password)
        val result = currentUser.linkWithCredential(credential)
        val uid = result.user?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(uid).get()
        val nombreExistente = userDoc.get("nombre") as? String ?: ""
        val nombre = nombreExistente.ifBlank { email.substringBefore("@") }
        updateUserProfile(uid, nombre, email)
        return UserResponse(
            uid = uid,
            nombre = nombre,
            email = email,
            apiKey = userDoc.get("apiKey") as? String ?: "",
            listas = (userDoc.get("listas") as? List<String>) ?: emptyList(),
            listaAlexa = userDoc.get("listaAlexa") as? String ?: "",
            alexaVinculada = userDoc.get("alexaVinculada") as? Boolean ?: false
        )
    }

    /**
     * Login con email y contraseña
     * Autentica y obtiene los datos del usuario desde Firestore
     */
    suspend fun loginWithEmail(email: String, password: String): UserResponse {
        val result = auth.signInWithEmailAndPassword(email, password)
        val uid = result.user?.uid.orEmpty()

        val userDoc = firebase.collection("usuarios")
            .document(uid)
            .get()

        return UserResponse(
            uid = uid,
            nombre = userDoc.get("nombre") as? String ?: "",
            email = result.user?.email.orEmpty(),
            apiKey = userDoc.get("apiKey") as? String ?: "",
            listas = (userDoc.get("listas") as? List<String>) ?: emptyList(),
            listaAlexa = userDoc.get("listaAlexa") as? String ?: "",
            alexaVinculada = userDoc.get("alexaVinculada") as? Boolean ?: false
        )
    }

    /**
     * Recuperar contraseña
     */
    suspend fun resetPassword(email: String) {
        auth.sendPasswordResetEmail(email)
    }

    suspend fun logOut(pushToken: String?) {
        if (pushToken != null) {
            quitarTokenPushDeEsteDispositivo(pushToken)
        }
        auth.signOut()
    }

    private suspend fun quitarTokenPushDeEsteDispositivo(token: String) {
        val uid = auth.currentUser?.uid ?: return
        try {
            firebase.collection("usuarios")
                .document(uid)
                .updateFields {
                    FieldPath("fcmTokens", token) to FieldValue.delete
                }
        } catch (e: Exception) {
        }
    }

    suspend fun guardarTokenPush(token: String) {
        val user = auth.currentUser ?: return
        if (user.isAnonymous) return
        firebase.collection("usuarios")
            .document(user.uid)
            .updateFields {
                FieldPath("fcmTokens", token, "plataforma") to getPlatform().name
                FieldPath("fcmTokens", token, "actualizado") to Timestamp.now()
                "idioma" to getPlatform().idioma
            }
    }

    /**
     * Obtener el usuario actual
     */
    suspend fun getActualUser(): UserResponse {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios")
            .document(userUID)
            .get()

        return UserResponse(
            uid = userUID,
            nombre = userDoc.get("nombre") as? String ?: "",
            email = userDoc.get("email") as? String ?: "",
            apiKey = userDoc.get("apiKey") as? String ?: "",
            listas = (userDoc.get("listas") as? List<String>) ?: emptyList(),
            listaAlexa = userDoc.get("listaAlexa") as? String ?: "",
            alexaVinculada = userDoc.get("alexaVinculada") as? Boolean ?: false
        )
    }

    /**
     * Crear nueva lista al registrar un usuario
     */
    suspend fun createNewListaCompra(): String {
        try {
            val docRef = firebase.collection("lista-compra")
                .add(
                    mapOf(
                        "createdAt" to Timestamp.now(),
                        "owner" to auth.currentUser?.uid
                    )
                )
            return docRef.id
        } catch (e: Exception) {
            throw Exception("Error al crear lista: ${e.message}", e)
        }
    }

    /**
     * Obtener notificaciones del usuario
     */
    fun getNotifications(): Flow<Notifications> {
        val userEmail = auth.currentUser?.email.orEmpty()
        if (userEmail.isEmpty()) {
            return flowOf(Notifications(emptyList()))
        }
        return firebase
            .collection("notifications")
            .where { "email".equalTo(userEmail) }
            .snapshots
            .map { querySnapshot ->
                val notificationsList = querySnapshot.documents.map { doc ->
                    doc.data<NotificationsReponse>().toDomain()
                }
                Notifications(notificationsList)
            }
    }

    /**
     * Mandar notificación para compartir lista a un usuario
     */
    suspend fun shareListaCompra(nombre: String, listaId: String, email: String) {
        try {
            // El nombre de la lista se resuelve aquí, donde sí hay permiso: quien
            // comparte lo tiene en su propio documento. El destinatario no puede
            // leer la lista ajena, así que viaja con la invitación.
            val userUID = auth.currentUser?.uid.orEmpty()
            val userDoc = firebase.collection("usuarios").document(userUID).get()
            @Suppress("UNCHECKED_CAST")
            val nombresListas = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
            val listaNombre = nombresListas[listaId] ?: try {
                firebase.collection("lista-compra").document(listaId).get()
                    .get("nombre") as? String
            } catch (e: Exception) {
                null
            }

            // Crear la notificación en la colección notifications
            firebase.collection("notifications")
                .add(
                    mapOf(
                        "nombre" to nombre,
                        "email" to email.trim().lowercase(),
                        "listaId" to listaId,
                        "listaNombre" to listaNombre.orEmpty()
                    )
                )
        } catch (e: Exception) {
            throw Exception("Error al compartir la lista: ${e.message}", e)
        }
    }

    suspend fun addSharedList(listaId: String, listaNombre: String): UserResponse {
        val uid = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(uid).get()
        val currentListas = (userDoc.get("listas") as? List<String>) ?: emptyList()
        val updatedListas = if (currentListas.contains(listaId)) {
            currentListas
        } else {
            currentListas + listaId
        }
        @Suppress("UNCHECKED_CAST")
        val currentNombres = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
        val updatedNombres = if (listaNombre.isBlank()) {
            currentNombres
        } else {
            currentNombres + (listaId to listaNombre)
        }
        firebase.collection("usuarios")
            .document(uid)
            .set(
                data = mapOf(
                    "listas" to updatedListas,
                    "nombresListas" to updatedNombres
                ),
                merge = true
            )
        return UserResponse(
            uid = uid,
            nombre = auth.currentUser?.displayName.orEmpty(),
            email = auth.currentUser?.email.orEmpty(),
            apiKey = "",
            listas = updatedListas
        )
    }

    suspend fun deleteNotification(listaId: String) {
        val userEmail = auth.currentUser?.email.orEmpty()
        firebase
            .collection("notifications")
            .where {
                "email".equalTo(userEmail) and "listaId".equalTo(listaId)
            }
            .get()
            .documents
            .forEach { doc ->
                doc.reference.delete()
            }

    }

    suspend fun deleteOwnerList() {
        val userUID = auth.currentUser?.uid.orEmpty()
        firebase
            .collection("lista-compra")
            .where {
                "owner".equalTo(userUID)
            }
            .get()
            .documents
            .forEach { doc ->
                doc.reference.delete()
            }
    }

    suspend fun deletFirestoreAccount(currentUser: FirebaseUser?) {
        val userUID = currentUser?.uid.orEmpty()
        val userEmail = currentUser?.email.orEmpty()
        try {
            firebase
                .collection("notifications")
                .where {
                    "email".equalTo(userEmail)
                }
                .get()
                .documents
                .forEach { doc ->
                    doc.reference.delete()
                }
            firebase
                .collection("usuarios")
                .document(userUID)
                .delete()
        } catch (e: Exception) {
            throw Exception("Error al borrar la cuenta de Firestore: ${e.message}", e)
        }
    }

    suspend fun deleteAccount() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            throw Exception("No hay usuario logueado. Por favor, inicia sesión para borrar la cuenta.")
        }
        deleteOwnerList()
        deletFirestoreAccount(currentUser)
        try {
            currentUser.delete()
        } catch (e: Exception) {
            if (e.message?.contains("recently authenticated") == true ||
                e.message?.contains("re-authenticate") == true) {
                throw Exception("Por seguridad, debes volver a iniciar sesión antes de borrar la cuenta.")
            } else {
                throw Exception("Error al borrar la cuenta de autenticación: ${e.message}")
            }
        }
        logOut(pushToken = null)
    }

    /**
     * Obtener info de todas las listas del usuario.
     * El nombre se lee primero del mapa `nombresListas` en el doc del usuario
     * (que el usuario siempre puede escribir), y hace fallback al doc de lista-compra.
     */
    suspend fun getListas(): List<ListaInfo> {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val listaIds = (userDoc.get("listas") as? List<String>) ?: emptyList()
        val defaultListaId = listaIds.firstOrNull() ?: ""
        @Suppress("UNCHECKED_CAST")
        val nombresListas = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
        val listaAlexa = userDoc.get("listaAlexa") as? String ?: ""

        val listasVivas = mutableListOf<ListaInfo>()
        val listasABorrar = mutableListOf<String>()

        listaIds.forEach { listaId ->
            val listaDoc = try {
                firebase.collection("lista-compra").document(listaId).get()
            } catch (e: Exception) {
                val nombre = nombresListas[listaId] ?: "Lista de la compra"
                listasVivas.add(
                    ListaInfo(id = listaId, nombre = nombre, isDefault = listaId == defaultListaId, esPropia = false)
                )
                return@forEach
            }
            if (!listaDoc.exists) {
                listasABorrar.add(listaId)
                return@forEach
            }
            val nombre = nombresListas[listaId] ?: (listaDoc.get("nombre") as? String ?: "Lista de la compra")
            val owner = listaDoc.get("owner") as? String
            listasVivas.add(
                ListaInfo(id = listaId, nombre = nombre, isDefault = listaId == defaultListaId, esPropia = owner == userUID)
            )
        }

        if (listasABorrar.isNotEmpty()) {
            podarListasInexistentes(userUID, listaIds, nombresListas, listaAlexa, listasABorrar)
        }

        return listasVivas
    }

    private suspend fun podarListasInexistentes(
        userUID: String,
        listaIds: List<String>,
        nombresListas: Map<String, String>,
        listaAlexa: String,
        idsABorrar: List<String>
    ) {
        try {
            val listasRestantes = listaIds - idsABorrar.toSet()
            val nombresRestantes = nombresListas - idsABorrar.toSet()
            val campos = mutableListOf<Pair<String, Any?>>(
                "listas" to listasRestantes,
                "nombresListas" to nombresRestantes
            )
            if (listaAlexa in idsABorrar) {
                campos.add("listaAlexa" to "")
            }
            firebase.collection("usuarios").document(userUID).update(*campos.toTypedArray())
        } catch (e: Exception) {
        }
    }

    suspend fun deleteLista(listaId: String, esPropia: Boolean) {
        val userUID = auth.currentUser?.uid.orEmpty()

        if (esPropia) {
            deleteProductosEnLotes(listaId)
            firebase.collection("lista-compra").document(listaId).delete()
        }

        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val currentListas = (userDoc.get("listas") as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val currentNombres = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
        val currentListaAlexa = userDoc.get("listaAlexa") as? String ?: ""

        val campos = mutableListOf<Pair<String, Any?>>(
            "listas" to (currentListas - listaId),
            "nombresListas" to (currentNombres - listaId)
        )
        if (currentListaAlexa == listaId) {
            campos.add("listaAlexa" to "")
        }
        firebase.collection("usuarios").document(userUID).update(*campos.toTypedArray())
    }

    private suspend fun deleteProductosEnLotes(listaId: String) {
        val productosCollection =
            firebase.collection("lista-compra").document(listaId).collection("productos")
        val documentos = productosCollection.get().documents
        documentos.chunked(500).forEach { lote ->
            val batch = firebase.batch()
            lote.forEach { documento -> batch.delete(documento.reference) }
            batch.commit()
        }
    }

    /**
     * Establecer una lista como predeterminada (mueve al inicio del array en Firestore)
     */
    suspend fun setDefaultLista(listaId: String) {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val currentListas = (userDoc.get("listas") as? List<String>) ?: emptyList()
        if (!currentListas.contains(listaId)) return
        val reordered = listOf(listaId) + currentListas.filter { it != listaId }
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf("listas" to reordered),
            merge = true
        )
    }

    /**
     * Leer la configuración de Alexa del usuario: a qué lista escribe (`listaAlexa`,
     * la escribe la app) y si la cuenta está vinculada (`alexaVinculada`, la escribe la
     * API vía Admin SDK; aquí solo se lee).
     */
    suspend fun getConfigAlexa(): AlexaConfig {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        return AlexaConfig(
            listaAlexa = userDoc.get("listaAlexa") as? String ?: "",
            alexaVinculada = userDoc.get("alexaVinculada") as? Boolean ?: false
        )
    }

    /**
     * Establecer a qué lista escribe Alexa.
     * Mismo patrón que setDefaultLista sobre el mismo documento: se comprueba que la
     * lista siga siendo del usuario antes de escribir, y merge = true para no pisar
     * el resto de campos.
     */
    suspend fun setListaAlexa(listaId: String) {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val currentListas = (userDoc.get("listas") as? List<String>) ?: emptyList()
        if (!currentListas.contains(listaId)) return
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf("listaAlexa" to listaId),
            merge = true
        )
    }

    // Sin tipo y con `as?`, como el resto de campos: no depende de cómo decodifique GitLive
    // un entero de 64 bits y acepta Int, Long o Double en las dos plataformas.
    private fun DocumentSnapshot.intOrZero(field: String): Int =
        (get(field) as? Number)?.toInt() ?: 0

    /**
     * Suma una compra completada y devuelve los contadores ya actualizados. Lee y escribe
     * en el mismo método para que el llamador evalúe la condición con el valor real del
     * servidor y no con una copia que pudo quedarse vieja en el estado de la pantalla.
     * Los usuarios anteriores a estos campos no los tienen: arrancan en cero.
     */
    suspend fun registrarCompraCompletada(): ContadoresResena {
        // Sin uid no se puede escribir: `document("")` lanza NSException en iOS, que
        // Kotlin/Native no convierte en Exception y por tanto no atrapa ningun catch
        // de la cadena. Se corta aqui; los contadores por defecto no piden resena.
        val userUID = auth.currentUser?.uid ?: return ContadoresResena()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val compras = userDoc.intOrZero("comprasCompletadas") + 1
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf("comprasCompletadas" to compras),
            merge = true
        )
        return ContadoresResena(
            comprasCompletadas = compras,
            resenaPedidaVersion = userDoc.get("resenaPedidaVersion") as? String ?: "",
            resenaPedidaCompras = userDoc.intOrZero("resenaPedidaCompras")
        )
    }

    suspend fun marcarResenaPedida(version: String, compras: Int) {
        val userUID = auth.currentUser?.uid ?: return
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf(
                "resenaPedidaVersion" to version,
                "resenaPedidaCompras" to compras
            ),
            merge = true
        )
    }

    /**
     * Renombrar una lista.
     * Guarda el nombre en `usuarios/{uid}.nombresListas` para evitar problemas
     * de permisos en `lista-compra/{listaId}` (documentos sin campo owner, listas compartidas…)
     */
    suspend fun renameNombreLista(listaId: String, nombre: String) {
        val userUID = auth.currentUser?.uid.orEmpty()
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        @Suppress("UNCHECKED_CAST")
        val currentNombres = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
        val updatedNombres = currentNombres + (listaId to nombre)
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf("nombresListas" to updatedNombres),
            merge = true
        )
    }

    /**
     * Crear una nueva lista y añadirla al usuario.
     * También guarda el nombre inicial en `nombresListas`.
     */
    suspend fun addNewLista(nombre: String): ListaInfo {
        val userUID = auth.currentUser?.uid.orEmpty()
        val docRef = firebase.collection("lista-compra").add(
            mapOf(
                "createdAt" to Timestamp.now(),
                "owner" to userUID,
                "nombre" to nombre
            )
        )
        val newListaId = docRef.id
        val userDoc = firebase.collection("usuarios").document(userUID).get()
        val currentListas = (userDoc.get("listas") as? List<String>) ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val currentNombres = (userDoc.get("nombresListas") as? Map<String, String>) ?: emptyMap()
        firebase.collection("usuarios").document(userUID).set(
            data = mapOf(
                "listas" to (currentListas + newListaId),
                "nombresListas" to (currentNombres + (newListaId to nombre))
            ),
            merge = true
        )
        return ListaInfo(id = newListaId, nombre = nombre, isDefault = false, esPropia = true)
    }
}
