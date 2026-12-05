package com.openminis.app.ui.megaapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class WorkspaceDestination(
    val title: String,
    val description: String,
    val action: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MegaAppHomeScreen(
    onOpenChat: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val destinations = listOf(
        WorkspaceDestination("AI Sohbet", "Modellerle konuş, görev ver ve araçları kullan.", onOpenChat),
        WorkspaceDestination("Projeler", "Çalışma alanlarını ve proje oturumlarını yönet.", onOpenProjects),
        WorkspaceDestination("Terminal", "Cihazdaki komut satırına ve geliştirme ortamına eriş.", onOpenTerminal),
        WorkspaceDestination("Modeller ve sağlayıcılar", "AI sağlayıcılarını ve model bağlantılarını düzenle.", onOpenProviders),
        WorkspaceDestination("Yetenekler ve araçlar", "Asistanın kullanabildiği yetenekleri yönet.", onOpenSkills),
        WorkspaceDestination("Linux ortamı", "Kurulu Linux kök dosya sistemlerini yönet.", onOpenLinux),
        WorkspaceDestination("Ayarlar ve güvenlik", "Uygulama, izinler ve çalışma tercihleri.", onOpenSettings),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MegaApp")
                        Text(
                            "Çalışma alanı",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Tüm geliştirme araçların tek merkezde.",
                style = MaterialTheme.typography.titleMedium,
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(destinations) { destination ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = destination.action),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                destination.title,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                destination.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Studio", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Kod, web ve APK üretim alanı sonraki geliştirme adımında bağlanacak.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
