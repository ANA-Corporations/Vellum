import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.util.Objects;


public class Main extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        // CHANGED: Load LoginUI instead of ChatUI
        FXMLLoader loader = new FXMLLoader(getClass().getResource("LoginUI.fxml"));
        stage.setScene(new Scene(loader.load()));
        // Load your logo image
        Image logo = new Image(Objects.requireNonNull(getClass().getResourceAsStream("resources/images/logo.png")));
        // Add it to the stage icons
        // stage.setMaximized(true); // <--- Yai line hatani hai
        stage.setWidth(1000);        // Default Width
        stage.setHeight(700);        // Default Height
        stage.setMinWidth(850);      // Is say choti na ho
        stage.setMinHeight(600);

        stage.getIcons().add(logo);
        stage.setTitle("Vellum"); // Title simple rakha

        stage.setMaximized(true);
        stage.show();
    }

}
